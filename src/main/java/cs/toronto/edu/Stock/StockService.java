package cs.toronto.edu.Stock;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;

public class StockService {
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

    // Prints the latest day's full stock data for the given stock symbol
    public void viewStock(String symbol) throws SQLException{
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
                    System.out.println("Timestamp: " + rs.getObject("timestamp"));
                    System.out.println("Open: " + rs.getDouble("openAt"));
                    System.out.println("High: " + rs.getDouble("high"));
                    System.out.println("Low: " + rs.getDouble("low"));
                    System.out.println("Close: " + rs.getDouble("closeAt"));
                    System.out.println("Volume: " + rs.getLong("volume"));
                }
            }
        }

    }

    // Adds daily stock data
    public void addDailyData(String symbol, LocalDate day, double open, double high, double low, double close, long volume) throws SQLException {
        if (open <= 0 || high <= 0 || low <= 0 || close <= 0 || volume < 0) {
            System.out.println("Prices must be positive and volume cannot be negative.");
            return;
        }
        if (low > high) {
            System.out.println("Low cannot be greater than high.");
            return;
        }
        if (hasDataForDay(symbol, day)) {
            System.out.println(symbol + " already has data for " + day + ".");
            return;
        }

        String insertStock = "INSERT INTO Stock (symbol) VALUES (?)";
        String insertDay = "INSERT INTO newStockDailyInfo " +
                           "(symbol, timestamp, openAt, high, low, closeAt, volume) " +
                           "VALUES (?, ?, ?, ?, ?, ?, ?)";

        conn.setAutoCommit(false);
        try {
            // A brand new symbol must be added to Stock first,
            // because newStockDailyInfo.symbol references Stock.
            if (!stockExists(symbol)) {
                try (PreparedStatement stmt = conn.prepareStatement(insertStock)) {
                    stmt.setString(1, symbol);
                    stmt.executeUpdate();
                }
                System.out.println("Added new stock " + symbol + ".");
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
            System.out.println("Recorded " + symbol + " for " + day + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }
}

    
    
