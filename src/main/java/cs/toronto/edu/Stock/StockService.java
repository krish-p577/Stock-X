package cs.toronto.edu.Stock;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

public class StockService {
    public record StockQuote(String symbol, LocalDateTime timestamp, double open, double high,
                             double low, double close, long volume) { }

    public record OperationResult(boolean success, String message) { }

    private final Connection conn;

    public StockService(Connection conn){
        this.conn = conn;
    }

    public boolean stockExists(String symbol) throws SQLException{
        String sql ="SELECT symbol FROM Stock WHERE symbol = ?";

        try(PreparedStatement stmt = conn.prepareStatement(sql)){
            stmt.setString(1, symbol);
            try(ResultSet rs = stmt.executeQuery()){
                return rs.next();
            }
        }
    }

    public boolean hasDataForDay(String symbol, LocalDate date) throws SQLException{
        String sql = "SELECT symbol FROM allStockDailyInfo WHERE symbol = ? AND timestamp = ?";
        try(PreparedStatement stmt = conn.prepareStatement(sql)){
            stmt.setString(1, symbol);
            stmt.setObject(2, date.atStartOfDay());
            try(ResultSet rs = stmt.executeQuery()){
                return rs.next();
            }
        }
    }

    public Double getLastClose(String symbol) throws SQLException{
        String sql = "SELECT closeAt FROM allStockDailyInfo "+
                        "WHERE symbol = ? " + 
                        "AND timestamp = (SELECT MAX(timestamp) FROM allStockDailyInfo "+
                        "WHERE symbol = ?)";
        try(PreparedStatement stmt = conn.prepareStatement(sql)){
            stmt.setString(1, symbol);
            stmt.setString(2, symbol);
            try(ResultSet rs = stmt.executeQuery()){
                if(rs.next()){
                    return rs.getDouble("closeAt");
                }
                return null;
            }
        }
    }

    public Optional<StockQuote> getLatestStock(String symbol) throws SQLException{
        String sql = "SELECT timestamp, openAt, high, low, closeAt, volume " + 
                    "FROM allStockDailyInfo " +
                    "WHERE symbol = ? " +
                    "AND timestamp = " +
                    "(SELECT MAX(timestamp) FROM allStockDailyInfo " +
                    "WHERE symbol = ?) " ;

        try(PreparedStatement stmt = conn.prepareStatement(sql)){
            stmt.setString(1, symbol);
            stmt.setString(2, symbol);
            try(ResultSet rs = stmt.executeQuery()){
                if(rs.next()){
                    return Optional.of(new StockQuote(symbol, rs.getTimestamp("timestamp").toLocalDateTime(),
                            rs.getDouble("openAt"), rs.getDouble("high"), rs.getDouble("low"),
                            rs.getDouble("closeAt"), rs.getLong("volume")));
                }
                return Optional.empty();
            }
        }
    }

    // CLI compatibility: presentation is separate from the shared query.
    public void viewStock(String symbol) throws SQLException {
        Optional<StockQuote> result = getLatestStock(symbol);
        if (result.isEmpty()) return;
        StockQuote quote = result.get();
        System.out.println("Timestamp: " + java.sql.Timestamp.valueOf(quote.timestamp()));
        System.out.println("Open: " + quote.open());
        System.out.println("High: " + quote.high());
        System.out.println("Low: " + quote.low());
        System.out.println("Close: " + quote.close());
        System.out.println("Volume: " + quote.volume());
    }

    // Adds daily stock data
    public OperationResult addDailyData(String symbol, LocalDate day, double open, double high, double low, double close, long volume) throws SQLException {
        if (!Double.isFinite(open) || !Double.isFinite(high) || !Double.isFinite(low) || !Double.isFinite(close)
                || open <= 0 || high <= 0 || low <= 0 || close <= 0 || volume < 0) {
            return new OperationResult(false, "Prices must be finite and positive and volume cannot be negative.");
        }
        if (low > high) {
            return new OperationResult(false, "Low cannot be greater than high.");
        }
        if (hasDataForDay(symbol, day)) {
            return new OperationResult(false, symbol + " already has data for " + day + ".");
        }

        String insertStock = "INSERT INTO Stock (symbol) VALUES (?)";
        String insertDay = "INSERT INTO newStockDailyInfo " +
                           "(symbol, timestamp, openAt, high, low, closeAt, volume) " +
                           "VALUES (?, ?, ?, ?, ?, ?, ?)";

        conn.setAutoCommit(false);
        try {
            boolean addedStock = false;
            // A brand new symbol must be added to Stock first,
            // because newStockDailyInfo.symbol references Stock.
            if (!stockExists(symbol)) {
                try (PreparedStatement stmt = conn.prepareStatement(insertStock)) {
                    stmt.setString(1, symbol);
                    stmt.executeUpdate();
                }
                addedStock = true;
            }

            try (PreparedStatement stmt = conn.prepareStatement(insertDay)) {
                stmt.setString(1, symbol);
                stmt.setObject(2, day.atStartOfDay());
                stmt.setDouble(3, open);
                stmt.setDouble(4, high);
                stmt.setDouble(5, low);
                stmt.setDouble(6, close);
                stmt.setLong(7, volume);
                stmt.executeUpdate();
            }

            conn.commit();
            return new OperationResult(true, (addedStock ? "Added new stock " + symbol + ".\n" : "")
                    + "Recorded " + symbol + " for " + day + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }
}

    
    
