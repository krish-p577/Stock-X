package cs.toronto.edu.Portfolio;

import java.math.BigDecimal;
import java.sql.*;
import cs.toronto.edu.Auth.CurrentUser;
import java.math.RoundingMode;
public class PortfolioService {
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
// Prints all the portfolios the current user has
    public void listPortfolios() throws SQLException {
        String sql = "SELECT p.portfolioId, p.portfolioName, p.cashAmount " +
                 "FROM Portfolio p JOIN ownsPortfolio o ON o.portfolioId = p.portfolioId " +
                 "WHERE o.userId = ? AND o.email = ? ORDER BY p.portfolioId";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, user.userId);
            stmt.setString(2, user.email);
            try (ResultSet rs = stmt.executeQuery()) {
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    System.out.printf("[%d] %-20s cash: $%s%n", rs.getInt("portfolioId"), rs.getString("portfolioName"), rs.getBigDecimal("cashAmount"));
                }
                if (!any) System.out.println("You have no portfolios created yet.");
            }
        }
    }

    public void depositPortfolio(int portfolioId, BigDecimal amount) throws SQLException {
        if (amount.signum() <= 0) {
        System.out.println("Amount must be positive.");
        return;
        }
        if (!ownsPortfolio(portfolioId)) {
            System.out.println("Portfolio not found.");
            return;
        }
        String sql = "UPDATE Portfolio SET cashAmount = cashAmount + ? WHERE portfolioId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setBigDecimal(1, amount);
            stmt.setInt(2, portfolioId);
            stmt.executeUpdate();
            System.out.println("Deposited $" + amount);
        }
    }

    public void withdrawPortfolio(int portfolioId, BigDecimal amount) throws SQLException {
        if (amount.signum() <= 0) {
            System.out.println("Amount must be positive.");
            return;
        }
        if (!ownsPortfolio(portfolioId)) {
            System.out.println("Portfolio not found.");
            return;
        }
        String sql = "UPDATE Portfolio SET cashAmount = cashAmount - ? WHERE portfolioId = ? AND cashAmount >= ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setBigDecimal(1, amount);
            stmt.setInt(2, portfolioId);
            stmt.setBigDecimal(3, amount);
            if (stmt.executeUpdate() == 0) {
                System.out.println("Insufficient funds.");
            } else {
            System.out.println("Withdrew $" + amount);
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

    public void buyStock(int portfolioId, String symbol, int shares) throws SQLException{
        if (shares <= 0) {
            System.out.println("Shares must be positive.");
            return;
        }
        if (!ownsPortfolio(portfolioId)) {
            System.out.println("Portfolio not found.");
            return;
        }
        BigDecimal price = getLastClose(symbol);
        if (price == null) {
            System.out.println("No price data for " + symbol + ".");
            return;
        }
        BigDecimal cost = price.multiply(BigDecimal.valueOf(shares)).setScale(2, RoundingMode.HALF_UP);

        String addShares = "INSERT INTO portfolioHasStock (portfolioId, symbol, shares) VALUES (?, ?, ?) " +
                           "ON CONFLICT (portfolioId, symbol) " +
                           "DO UPDATE SET shares = portfolioHasStock.shares + EXCLUDED.shares";

        conn.setAutoCommit(false);
        try {
            if (!takeCash(portfolioId, cost)) {
                conn.rollback();
                System.out.println("Insufficient funds. Cost is $" + cost + ".");
                return;
            }
            try (PreparedStatement stmt = conn.prepareStatement(addShares)) {
                stmt.setInt(1, portfolioId);
                stmt.setString(2, symbol);
                stmt.setInt(3, shares);
                stmt.executeUpdate();
            }
            conn.commit();
            System.out.println("Bought " + shares + " " + symbol + " at $" + price + " for $" + cost + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public void sellStock(int portfolioId, String symbol, int shares) throws SQLException {
        if (shares <= 0) {
            System.out.println("Shares must be positive.");
            return;
        }
        if (!ownsPortfolio(portfolioId)) {
            System.out.println("Portfolio not found.");
            return;
        }
        BigDecimal price = getLastClose(symbol);
        if (price == null) {
            System.out.println("No price data for " + symbol + ".");
            return;
        }
        BigDecimal proceeds = price.multiply(BigDecimal.valueOf(shares)).setScale(2, RoundingMode.HALF_UP);

        String removeShares = "UPDATE portfolioHasStock SET shares = shares - ? " +
                              "WHERE portfolioId = ? AND symbol = ? AND shares >= ?";
        String deleteEmpty = "DELETE FROM portfolioHasStock " +
                             "WHERE portfolioId = ? AND symbol = ? AND shares = 0";

        conn.setAutoCommit(false);
        try {
            try (PreparedStatement stmt = conn.prepareStatement(removeShares)) {
                stmt.setInt(1, shares);
                stmt.setInt(2, portfolioId);
                stmt.setString(3, symbol);
                stmt.setInt(4, shares);
                if (stmt.executeUpdate() == 0) {
                    conn.rollback();
                    System.out.println("You don't own " + shares + " shares of " + symbol + ".");
                    return;
                }
            }
            try (PreparedStatement stmt = conn.prepareStatement(deleteEmpty)) {
                stmt.setInt(1, portfolioId);
                stmt.setString(2, symbol);
                stmt.executeUpdate();
            }
            addCash(portfolioId, proceeds);
            conn.commit();
            System.out.println("Sold " + shares + " " + symbol + " at $" + price + " for $" + proceeds + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public void viewPortfolio(int portfolioId) throws SQLException {
        if (!ownsPortfolio(portfolioId)) {
            System.out.println("Portfolio not found.");
            return;
        }

        BigDecimal cash;
        String cashSql = "SELECT portfolioName, cashAmount FROM Portfolio WHERE portfolioId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(cashSql)) {
            stmt.setInt(1, portfolioId);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                cash = rs.getBigDecimal("cashAmount");
                System.out.println("\nPortfolio: " + rs.getString("portfolioName"));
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

        BigDecimal stockTotal = BigDecimal.ZERO;
        System.out.printf("%-8s %8s %12s %14s%n", "Symbol", "Shares", "Last close", "Market value");
        try (PreparedStatement stmt = conn.prepareStatement(holdingsSql)) {
            stmt.setInt(1, portfolioId);
            try (ResultSet rs = stmt.executeQuery()) {
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    BigDecimal close = rs.getBigDecimal("lastClose");
                    BigDecimal value = rs.getBigDecimal("marketValue");
                    if (value != null) {
                        value = value.setScale(2, RoundingMode.HALF_UP);
                        stockTotal = stockTotal.add(value);
                    }
                    System.out.printf("%-8s %8d %12s %14s%n", rs.getString("symbol"), rs.getInt("shares"),
                            close == null ? "n/a" : close.toPlainString(),
                            value == null ? "n/a" : value.toPlainString());
                }
                if (!any) System.out.println("(no stocks)");
            }
        }

        System.out.println("Cash:         $" + cash);
        System.out.println("Stocks value: $" + stockTotal);
        System.out.println("Total value:  $" + cash.add(stockTotal));
    }

    // Transferring cash from one portfolio to another
    public void transferCash(int fromId, int toId, BigDecimal amount) throws SQLException {
        if (amount.signum() <= 0) {
            System.out.println("Amount must be positive.");
            return;
        }
        if (fromId == toId) {
            System.out.println("Pick two different portfolios.");
            return;
        }
        if (!ownsPortfolio(fromId) || !ownsPortfolio(toId)) {
            System.out.println("Portfolio not found.");
            return;
        }

        conn.setAutoCommit(false);
        try {
            if (!takeCash(fromId, amount)) {
                conn.rollback();
                System.out.println("Insufficient funds.");
                return;
            }
            addCash(toId, amount);
            conn.commit();
            System.out.println("Moved $" + amount + " from portfolio " + fromId + " to " + toId + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }
}   