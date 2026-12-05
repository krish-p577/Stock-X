package cs.toronto.edu.Portfolio;

import java.math.BigDecimal;
import java.sql.*;
import cs.toronto.edu.Auth.CurrentUser;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
public class PortfolioService {
    public record PortfolioSummary(int id, String name, BigDecimal cash) { }

    /** Missing prices are represented by null lastClose and marketValue. */
    public record PortfolioHolding(String symbol, int shares, BigDecimal lastClose, BigDecimal marketValue) { }

    public record PortfolioDetails(PortfolioSummary portfolio, List<PortfolioHolding> holdings, BigDecimal stockTotal) {
        public PortfolioDetails { holdings = List.copyOf(holdings); }
    }

    public record OperationResult(boolean success, String message) { }

    public record StockStatistics(String symbol, Double priceCv, Double beta) { }
    public record PortfolioStatistics(List<String> symbols, int pricesUsed, String from, String to,
                                      List<StockStatistics> stocks, List<List<Double>> covariance) { }

    private final Connection conn;
    private final CurrentUser user;

    public PortfolioService(Connection conn, CurrentUser user){
        this.conn = conn;
        this.user = user;
    }

    // find if the user owns this portfolio
    public boolean ownsPortfolio(int portfolioId) throws SQLException{
        String sql ="SELECT 1 FROM ownsPortfolio WHERE userId = ? AND email = ? AND portfolioId = ?";
        try(PreparedStatement stmt = conn.prepareStatement(sql)){
            stmt.setInt(1, user.userId);
            stmt.setString(2, user.email);
            stmt.setInt(3, portfolioId);
            try(ResultSet rs = stmt.executeQuery()){
                return rs.next();
            }
        }
    }

// creating a new portfolio, returns portfolioId
    public int createPortfolio(String name) throws SQLException {
        String insertPortfolio= "INSERT INTO Portfolio (portfolioName) VALUES (?) RETURNING portfolioId";
        String insertOwnsPortfolio = "INSERT INTO ownsPortfolio (portfolioId, userId, email) VALUES (?, ?, ?)";

        conn.setAutoCommit(false);
        try{
            int portfolioId;
            try(PreparedStatement stmt = conn.prepareStatement(insertPortfolio)){
                stmt.setString(1, name);
                try(ResultSet rs = stmt.executeQuery()){
                    rs.next();
                    portfolioId = rs.getInt("portfolioId");
                }
            }
            try(PreparedStatement stmt = conn.prepareStatement(insertOwnsPortfolio)){
                stmt.setInt(1, portfolioId);
                stmt.setInt(2, user.userId);
                stmt.setString(3, user.email);
                stmt.executeUpdate();

            }
            conn.commit();
            return portfolioId;
        } catch(SQLException e){
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }
    public List<PortfolioSummary> getPortfolios() throws SQLException {
        String sql = "SELECT p.portfolioId, p.portfolioName, p.cashAmount " +
                 "FROM Portfolio p JOIN ownsPortfolio o ON o.portfolioId = p.portfolioId " +
                 "WHERE o.userId = ? AND o.email = ? ORDER BY p.portfolioId";
        List<PortfolioSummary> portfolios = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, user.userId);
            stmt.setString(2, user.email);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    portfolios.add(new PortfolioSummary(rs.getInt("portfolioId"),
                            rs.getString("portfolioName"), rs.getBigDecimal("cashAmount")));
                }
            }
        }
        return List.copyOf(portfolios);
    }

    // CLI compatibility: presentation stays outside the data-returning operation.
    public void listPortfolios() throws SQLException {
        List<PortfolioSummary> portfolios = getPortfolios();
        for (PortfolioSummary portfolio : portfolios) {
            System.out.printf("[%d] %-20s cash: $%s%n", portfolio.id(), portfolio.name(), portfolio.cash());
        }
        if (portfolios.isEmpty()) System.out.println("You have no portfolios created yet.");
    }

    public OperationResult depositPortfolio(int portfolioId, BigDecimal amount) throws SQLException {
        if (amount.signum() <= 0) {
            return new OperationResult(false, "Amount must be positive.");
        }
        if (!ownsPortfolio(portfolioId)) {
            return new OperationResult(false, "Portfolio not found.");
        }
        String sql = "UPDATE Portfolio SET cashAmount = cashAmount + ? WHERE portfolioId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setBigDecimal(1, amount);
            stmt.setInt(2, portfolioId);
            if (stmt.executeUpdate() == 0) return new OperationResult(false, "Portfolio not found.");
            return new OperationResult(true, "Deposited $" + amount);
        }
    }

    public OperationResult withdrawPortfolio(int portfolioId, BigDecimal amount) throws SQLException {
        if (amount.signum() <= 0) {
            return new OperationResult(false, "Amount must be positive.");
        }
        if (!ownsPortfolio(portfolioId)) {
            return new OperationResult(false, "Portfolio not found.");
        }
        String sql = "UPDATE Portfolio SET cashAmount = cashAmount - ? WHERE portfolioId = ? AND cashAmount >= ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setBigDecimal(1, amount);
            stmt.setInt(2, portfolioId);
            stmt.setBigDecimal(3, amount);
            if (stmt.executeUpdate() == 0) {
                return new OperationResult(false, "Insufficient funds.");
            } else {
                return new OperationResult(true, "Withdrew $" + amount);
            }
        }
    }

    // This gets the last closing price for a stock symbol
    private BigDecimal getLastClose(String symbol) throws SQLException {
        String sql = "SELECT closeAt FROM stockDailyInfo WHERE symbol = ? " +
                     "ORDER BY timestamp DESC LIMIT 1";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, symbol);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getBigDecimal("closeAt") : null;
            }
        }
    }

    // These are helpers to check if a user can buy , might be redundant as its simkilar to withdrawPortfolio
    private boolean takeCash(int portfolioId, BigDecimal amount) throws SQLException {
        String sql = "UPDATE Portfolio SET cashAmount = cashAmount - ? " +
                     "WHERE portfolioId = ? AND cashAmount >= ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setBigDecimal(1, amount);
            stmt.setInt(2, portfolioId);
            stmt.setBigDecimal(3, amount);
            return stmt.executeUpdate() == 1;
        }
    }

    private void addCash(int portfolioId, BigDecimal amount) throws SQLException {
        String sql = "UPDATE Portfolio SET cashAmount = cashAmount + ? WHERE portfolioId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setBigDecimal(1, amount);
            stmt.setInt(2, portfolioId);
            stmt.executeUpdate();
        }
    }


    // ------ Buying and selling shii --------------

    public OperationResult buyStock(int portfolioId, String symbol, int shares) throws SQLException{
        if (shares <= 0) {
            return new OperationResult(false, "Shares must be positive.");
        }
        if (!ownsPortfolio(portfolioId)) {
            return new OperationResult(false, "Portfolio not found.");
        }
        BigDecimal price = getLastClose(symbol);
        if (price == null) {
            return new OperationResult(false, "No price data for " + symbol + ".");
        }
        BigDecimal cost = price.multiply(BigDecimal.valueOf(shares)).setScale(2, RoundingMode.HALF_UP);

        String addShares = "INSERT INTO portfolioHasStock (portfolioId, symbol, shares) VALUES (?, ?, ?) " +
                           "ON CONFLICT (portfolioId, symbol) " +
                           "DO UPDATE SET shares = portfolioHasStock.shares + EXCLUDED.shares";

        conn.setAutoCommit(false);
        try {
            if (!takeCash(portfolioId, cost)) {
                conn.rollback();
                return new OperationResult(false, "Insufficient funds. Cost is $" + cost + ".");
            }
            try (PreparedStatement stmt = conn.prepareStatement(addShares)) {
                stmt.setInt(1, portfolioId);
                stmt.setString(2, symbol);
                stmt.setInt(3, shares);
                stmt.executeUpdate();
            }
            conn.commit();
            return new OperationResult(true, "Bought " + shares + " " + symbol + " at $" + price + " for $" + cost + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public OperationResult sellStock(int portfolioId, String symbol, int shares) throws SQLException {
        if (shares <= 0) {
            return new OperationResult(false, "Shares must be positive.");
        }
        if (!ownsPortfolio(portfolioId)) {
            return new OperationResult(false, "Portfolio not found.");
        }
        BigDecimal price = getLastClose(symbol);
        if (price == null) {
            return new OperationResult(false, "No price data for " + symbol + ".");
        }
        BigDecimal proceeds = price.multiply(BigDecimal.valueOf(shares)).setScale(2, RoundingMode.HALF_UP);

        // Full sales delete the holding directly: CHECK (shares > 0) forbids
        // decrementing to zero first. Partial sales always leave positive shares.
        String deleteHolding = "DELETE FROM portfolioHasStock " +
                               "WHERE portfolioId = ? AND symbol = ? AND shares = ?";
        String removeShares = "UPDATE portfolioHasStock SET shares = shares - ? " +
                              "WHERE portfolioId = ? AND symbol = ? AND shares > ?";

        conn.setAutoCommit(false);
        try {
            boolean soldAll;
            try (PreparedStatement stmt = conn.prepareStatement(deleteHolding)) {
                stmt.setInt(1, portfolioId);
                stmt.setString(2, symbol);
                stmt.setInt(3, shares);
                soldAll = stmt.executeUpdate() == 1;
            }
            if (!soldAll) {
                try (PreparedStatement stmt = conn.prepareStatement(removeShares)) {
                    stmt.setInt(1, shares);
                    stmt.setInt(2, portfolioId);
                    stmt.setString(3, symbol);
                    stmt.setInt(4, shares);
                    if (stmt.executeUpdate() == 0) {
                        conn.rollback();
                        return new OperationResult(false, "You don't own " + shares + " shares of " + symbol + ".");
                    }
                }
            }
            addCash(portfolioId, proceeds);
            conn.commit();
            return new OperationResult(true, "Sold " + shares + " " + symbol + " at $" + price + " for $" + proceeds + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public Optional<PortfolioDetails> getPortfolio(int portfolioId) throws SQLException {
        if (!ownsPortfolio(portfolioId)) return Optional.empty();

        PortfolioSummary portfolio;
        String cashSql = "SELECT portfolioName, cashAmount FROM Portfolio WHERE portfolioId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(cashSql)) {
            stmt.setInt(1, portfolioId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                portfolio = new PortfolioSummary(portfolioId, rs.getString("portfolioName"),
                        rs.getBigDecimal("cashAmount"));
            }
        }

        String holdingsSql =
            "SELECT h.symbol, h.shares, lp.closeAt AS lastClose, h.shares * lp.closeAt AS marketValue " +
            "FROM portfolioHasStock h " +
            "LEFT JOIN LATERAL ( " +
            "    SELECT closeAt FROM stockDailyInfo s " +
            "    WHERE s.symbol = h.symbol ORDER BY s.timestamp DESC LIMIT 1 " +
            ") lp ON TRUE " +
            "WHERE h.portfolioId = ? ORDER BY h.symbol";

        List<PortfolioHolding> holdings = new ArrayList<>();
        BigDecimal stockTotal = BigDecimal.ZERO;
        try (PreparedStatement stmt = conn.prepareStatement(holdingsSql)) {
            stmt.setInt(1, portfolioId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    BigDecimal close = rs.getBigDecimal("lastClose");
                    BigDecimal value = rs.getBigDecimal("marketValue");
                    if (value != null) {
                        value = value.setScale(2, RoundingMode.HALF_UP);
                        stockTotal = stockTotal.add(value);
                    }
                    holdings.add(new PortfolioHolding(rs.getString("symbol"), rs.getInt("shares"), close, value));
                }
            }
        }
        return Optional.of(new PortfolioDetails(portfolio, holdings, stockTotal));
    }

    public Optional<PortfolioStatistics> getPortfolioStatistics(int portfolioId) throws SQLException {
        Optional<PortfolioDetails> details = getPortfolio(portfolioId);
        if (details.isEmpty()) return Optional.empty();
        List<String> symbols = details.get().holdings().stream().map(PortfolioHolding::symbol).toList();
        if (symbols.isEmpty()) {
            return Optional.of(new PortfolioStatistics(symbols, 0, null, null, List.of(), List.of()));
        }

        Map<String, Map<LocalDate, Double>> closes = new HashMap<>();
        for (String symbol : symbols) closes.put(symbol, new HashMap<>());
        String sql = "SELECT h.symbol, p.timestamp, p.closeAt FROM portfolioHasStock h " +
                "LEFT JOIN LATERAL (SELECT timestamp, closeAt FROM allStockDailyInfo " +
                "WHERE symbol = h.symbol AND closeAt > 0 ORDER BY timestamp DESC LIMIT 252) p ON TRUE " +
                "WHERE h.portfolioId = ? ORDER BY h.symbol, p.timestamp DESC";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, portfolioId);
            try (ResultSet rows = stmt.executeQuery()) {
                while (rows.next()) {
                    Timestamp timestamp = rows.getTimestamp("timestamp");
                    if (timestamp == null) continue;
                    double close = rows.getDouble("closeAt");
                    if (Double.isFinite(close) && close > 0) {
                        Map<LocalDate, Double> stockCloses = closes.get(rows.getString("symbol"));
                        if (stockCloses != null) {
                            stockCloses.putIfAbsent(timestamp.toLocalDateTime().toLocalDate(), close);
                        }
                    }
                }
            }
        }

        TreeSet<LocalDate> shared = new TreeSet<>(closes.get(symbols.get(0)).keySet());
        for (String symbol : symbols) shared.retainAll(closes.get(symbol).keySet());
        List<LocalDate> dates = shared.stream().sorted(Comparator.reverseOrder()).limit(60).sorted().toList();
        int priceCount = dates.size();
        int returnCount = Math.max(0, priceCount - 1);
        int stockCount = symbols.size();
        double[][] prices = new double[stockCount][priceCount];
        double[][] returns = new double[stockCount][returnCount];
        for (int stock = 0; stock < stockCount; stock++) {
            Map<LocalDate, Double> stockCloses = closes.get(symbols.get(stock));
            for (int day = 0; day < priceCount; day++) prices[stock][day] = stockCloses.get(dates.get(day));
            for (int day = 0; day < returnCount; day++) {
                returns[stock][day] = prices[stock][day + 1] / prices[stock][day] - 1;
            }
        }

        double[] basket = new double[returnCount];
        if (returnCount >= 10) {
            for (int day = 0; day < returnCount; day++) {
                for (int stock = 0; stock < stockCount; stock++) basket[day] += returns[stock][day] / stockCount;
            }
        }
        double basketVariance = returnCount >= 10 ? covariance(basket, basket) : 0;
        List<StockStatistics> stockStatistics = new ArrayList<>();
        List<List<Double>> covarianceMatrix = new ArrayList<>();
        for (int stock = 0; stock < stockCount; stock++) {
            Double cv = null;
            Double beta = null;
            if (returnCount >= 10) {
                double average = mean(prices[stock]);
                if (average > 0) cv = finite(Math.sqrt(covariance(prices[stock], prices[stock])) / average);
                if (basketVariance > 0) beta = finite(covariance(returns[stock], basket) / basketVariance);
            }
            stockStatistics.add(new StockStatistics(symbols.get(stock), cv, beta));
            List<Double> covRow = new ArrayList<>();
            for (int other = 0; other < stockCount; other++) {
                Double cov = returnCount >= 10 ? finite(covariance(returns[stock], returns[other])) : null;
                covRow.add(cov);
            }
            covarianceMatrix.add(Collections.unmodifiableList(covRow));
        }
        return Optional.of(new PortfolioStatistics(symbols, priceCount,
                dates.isEmpty() ? null : dates.get(0).toString(),
                dates.isEmpty() ? null : dates.get(priceCount - 1).toString(),
                List.copyOf(stockStatistics), List.copyOf(covarianceMatrix)));
    }

    private static double mean(double[] values) {
        double sum = 0;
        for (double value : values) sum += value;
        return sum / values.length;
    }

    private static double covariance(double[] left, double[] right) {
        double leftMean = mean(left);
        double rightMean = mean(right);
        double sum = 0;
        for (int index = 0; index < left.length; index++) {
            sum += (left[index] - leftMean) * (right[index] - rightMean);
        }
        return sum / (left.length - 1);
    }

    private static Double finite(double value) {
        return Double.isFinite(value) ? value : null;
    }

    public void viewPortfolio(int portfolioId) throws SQLException {
        Optional<PortfolioDetails> result = getPortfolio(portfolioId);
        if (result.isEmpty()) {
            System.out.println("Portfolio not found.");
            return;
        }
        PortfolioDetails details = result.get();
        System.out.println("\nPortfolio: " + details.portfolio().name());
        System.out.printf("%-8s %8s %12s %14s%n", "Symbol", "Shares", "Last close", "Market value");
        for (PortfolioHolding holding : details.holdings()) {
            System.out.printf("%-8s %8d %12s %14s%n", holding.symbol(), holding.shares(),
                    holding.lastClose() == null ? "n/a" : holding.lastClose().toPlainString(),
                    holding.marketValue() == null ? "n/a" : holding.marketValue().toPlainString());
        }
        if (details.holdings().isEmpty()) System.out.println("(no stocks)");
        System.out.println("Cash:         $" + details.portfolio().cash());
        System.out.println("Stocks value: $" + details.stockTotal());
        System.out.println("Total value:  $" + details.portfolio().cash().add(details.stockTotal()));
    }

    // Transferring cash from one portfolio to another
    public OperationResult transferCash(int fromId, int toId, BigDecimal amount) throws SQLException {
        if (amount.signum() <= 0) {
            return new OperationResult(false, "Amount must be positive.");
        }
        if (fromId == toId) {
            return new OperationResult(false, "Pick two different portfolios.");
        }
        if (!ownsPortfolio(fromId) || !ownsPortfolio(toId)) {
            return new OperationResult(false, "Portfolio not found.");
        }

        conn.setAutoCommit(false);
        try {
            if (!takeCash(fromId, amount)) {
                conn.rollback();
                return new OperationResult(false, "Insufficient funds.");
            }
            addCash(toId, amount);
            conn.commit();
            return new OperationResult(true, "Moved $" + amount + " from portfolio " + fromId + " to " + toId + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }
}
