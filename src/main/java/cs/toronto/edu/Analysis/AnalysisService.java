package cs.toronto.edu.Analysis;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/** Analysis operations shared by the CLI and web UI. */
public class AnalysisService {
    public record ClosingPrice(LocalDateTime timestamp, Double close) { }
    public record SimulatedPrice(LocalDate date, double close) { }

    private final Connection conn;
    private final DoubleSupplier random;

    public AnalysisService(Connection conn) {
        this(conn, Math::random);
    }

    AnalysisService(Connection conn, DoubleSupplier random) {
        this.conn = conn;
        this.random = random;
    }

    public List<ClosingPrice> getHistoricalPrices(String symbol, LocalDateTime from, LocalDateTime to)
            throws SQLException {
        if (from.isAfter(to)) throw new IllegalArgumentException("Start must not be after end.");
        String sql = "SELECT timestamp, closeAt FROM allStockDailyInfo "
                + "WHERE symbol = ? AND timestamp BETWEEN ? AND ? ORDER BY timestamp ASC";
        List<ClosingPrice> prices = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, symbol);
            stmt.setObject(2, from);
            stmt.setObject(3, to);
            try (ResultSet rows = stmt.executeQuery()) {
                while (rows.next()) {
                    double close = rows.getDouble("closeAt");
                    Double closingPrice = rows.wasNull() ? null : close;
                    prices.add(new ClosingPrice(rows.getTimestamp("timestamp").toLocalDateTime(),
                            closingPrice));
                }
            }
        }
        return List.copyOf(prices);
    }

    public List<SimulatedPrice> simulatePrices(String symbol, LocalDateTime now, LocalDate endDate)
            throws SQLException {
        LocalDate today = now.toLocalDate();
        if (!endDate.isAfter(today)) throw new IllegalArgumentException("Choose an end date in the future.");
        String sql = "SELECT closeAt FROM allStockDailyInfo "
                + "WHERE symbol = ? AND timestamp <= ? AND closeAt IS NOT NULL "
                + "ORDER BY timestamp DESC LIMIT 30";
        double totalClose = 0;
        int count = 0;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, symbol);
            stmt.setObject(2, now);
            try (ResultSet rows = stmt.executeQuery()) {
                while (rows.next()) {
                    totalClose += rows.getDouble("closeAt");
                    count++;
                }
            }
        }
        if (count == 0) return List.of();

        // Preserve the existing simulation, including calendar days and random drift.
        double predictedClose = totalClose / count;
        double dailyGrowth = predictedClose * 0.005;
        List<SimulatedPrice> prices = new ArrayList<>();
        for (LocalDate date = today.plusDays(1); !date.isAfter(endDate); date = date.plusDays(1)) {
            double randomChange = random.getAsDouble() * 10 - 5;
            predictedClose = Math.max(0, predictedClose + randomChange + dailyGrowth);
            prices.add(new SimulatedPrice(date, predictedClose));
            dailyGrowth *= 1.005;
        }
        return List.copyOf(prices);
    }
}
