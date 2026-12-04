package cs.toronto.edu.Portfolio;

import java.math.BigDecimal;
import java.sql.*;
import cs.toronto.edu.Auth.CurrentUser;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
public class PortfolioService {
    public record PortfolioSummary(int id, String name, BigDecimal cash) { }

    /** Missing prices are represented by null lastClose and marketValue. */
    public record PortfolioHolding(String symbol, int shares, BigDecimal lastClose, BigDecimal marketValue) { }

    public record PortfolioDetails(PortfolioSummary portfolio, List<PortfolioHolding> holdings, BigDecimal stockTotal) {
        public PortfolioDetails { holdings = List.copyOf(holdings); }
    }

    public record OperationResult(boolean success, String message) { }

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
