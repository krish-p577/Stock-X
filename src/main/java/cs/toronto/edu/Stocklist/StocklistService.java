package cs.toronto.edu.Stocklist;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Stock.StockService;

public class StocklistService{
    private final Connection conn;
    private final CurrentUser user;
    private final StockService stocks;

    public StocklistService(Connection conn, CurrentUser user){
        this.conn = conn;
        this.user=user;
        this.stocks = new StockService(conn);
    }

    // HELPER: Returns true if the current user is the owner
    private boolean isOwner(int stocklistId) throws SQLException{
        String sql = "SELECT stocklistId FROM ownsStocklist WHERE stocklistId = ? AND userId = ? AND email = ?";
        try(PreparedStatement stmt = conn.prepareStatement(sql)){
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, user.userId);
            stmt.setString(3, user.email);
            try(ResultSet rs = stmt.executeQuery()){
                return rs.next();
            }
        }
    }

    // HELPER: this is to see if the stocklist is set to public 
    private boolean isPublic(int stocklistId) throws SQLException{
        String sql = "SELECT isPublic FROM Stocklist WHERE stocklistId = ?";
        try(PreparedStatement stmt = conn.prepareStatement(sql)){
            stmt.setInt(1, stocklistId);
            try(ResultSet rs = stmt.executeQuery()){
                if(rs.next()){
                    return rs.getBoolean("isPublic");
                }
                return false;
            }
        }
    }

    // this checks if the stocklist is shared with the current logged in user by the stocklist owner
    private boolean isSharedWithMe(int stocklistId) throws SQLException{
        String sql="SELECT stocklistId FROM canViewStocklist "+
                    "WHERE stocklistId = ? AND userId = ? AND email = ?";
        try(PreparedStatement stmt = conn.prepareStatement(sql)){
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, user.userId);
            stmt.setString(3, user.email);
            try(ResultSet rs = stmt.executeQuery()){
                return rs.next();
            }
        }
    }
    // check if current user can access the stocklist either by being owner, public stocklist or shared stocklist
    public boolean canAccess(int stocklistId) throws SQLException{
        return isOwner(stocklistId) || isPublic(stocklistId) || isSharedWithMe(stocklistId);
    }

    // gets num of  users this list has been shared with.
    private int countShares(int stocklistId) throws SQLException {
        String sql = "SELECT COUNT(*) AS total FROM canViewStocklist WHERE stocklistId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                return rs.getInt("total");
            }
        }
    }
    // HELPER: Finds another user by username. Returns null if there is no such user.
    private CurrentUser findUser(String username) throws SQLException {
        String sql = "SELECT userId, email, username FROM Users WHERE username = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, username);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return new CurrentUser(rs.getInt("userId"), rs.getString("email"), rs.getString("username"));
                }
                return null;
            }
        }
    }

    // HELPER: ts checking if two mfs are friends fr 
    private boolean areFriends(CurrentUser other) throws SQLException {
        String sql = "SELECT status FROM Friends " +
                     "WHERE status = 'accepted' " +
                     "AND ((requesterId = ? AND requesterEmail = ? AND receiverId = ? AND receiverEmail = ?) " +
                     "  OR (requesterId = ? AND requesterEmail = ? AND receiverId = ? AND receiverEmail = ?))";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            // me -> them
            stmt.setInt(1, user.userId);
            stmt.setString(2, user.email);
            stmt.setInt(3, other.userId);
            stmt.setString(4, other.email);
            // them -> me
            stmt.setInt(5, other.userId);
            stmt.setString(6, other.email);
            stmt.setInt(7, user.userId);
            stmt.setString(8, user.email);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    // Creating a stocklist
    public int createStocklist(String name) throws SQLException{
        String insertList = "INSERT INTO Stocklist (stocklistName) VALUES (?) RETURNING stocklistId";
        String insertOwner = "INSERT INTO ownsStocklist (stocklistId, userId, email) VALUES (?, ?, ?)";
        
        conn.setAutoCommit(false);
        try {
            int stocklistId;
            try (PreparedStatement stmt = conn.prepareStatement(insertList)) {
                stmt.setString(1, name);
                try (ResultSet rs = stmt.executeQuery()) {
                    rs.next();
                    stocklistId = rs.getInt("stocklistId");
                }
            }
            try (PreparedStatement stmt = conn.prepareStatement(insertOwner)) {
                stmt.setInt(1, stocklistId);
                stmt.setInt(2, user.userId);
                stmt.setString(3, user.email);
                stmt.executeUpdate();
            }
            conn.commit();
            return stocklistId;
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public void deleteStocklist(int stocklistId) throws SQLException {
        if (!isOwner(stocklistId)) {
            System.out.println("You can only delete stock lists you created.");
            return;
        }

        // Delete everything that got the foreign key. Should use ON DELETE
        String[] deletes = {
            "DELETE FROM Reviews WHERE stocklistId = ?",
            "DELETE FROM canViewStocklist WHERE stocklistId = ?",
            "DELETE FROM stocklistHasStock WHERE stocklistId = ?",
            "DELETE FROM ownsStocklist WHERE stocklistId = ?",
            "DELETE FROM Stocklist WHERE stocklistId = ?"
        };

        conn.setAutoCommit(false);
        try {
            for (String sql : deletes) {
                try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                    stmt.setInt(1, stocklistId);
                    stmt.executeUpdate();
                }
            }
            conn.commit();
            System.out.println("Deleted stock list " + stocklistId + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // ------- ADDING and REMOVING STOCKS ---------------------------------,./!@#$%^&*()(*&^%$#@#$%^&*(*&^%$#@#$%^&*(*&^%$#)))
    public void addStock(int stocklistId, String symbol, int shares) throws SQLException {
        if (shares <= 0) {
            System.out.println("Shares must be positive.");
            return;
        }
        if (!isOwner(stocklistId)) {
            System.out.println("You can only edit stock lists you created.");
            return;
        }
        if (!stocks.stockExists(symbol)) {
            System.out.println("Unknown stock " + symbol + ".");
            return;
        }

        // Is this stock already in the list?
        String findSql = "SELECT shares FROM stocklistHasStock WHERE stocklistId = ? AND symbol = ?";
        boolean alreadyInList;
        try (PreparedStatement stmt = conn.prepareStatement(findSql)) {
            stmt.setInt(1, stocklistId);
            stmt.setString(2, symbol);
            try (ResultSet rs = stmt.executeQuery()) {
                alreadyInList = rs.next();
            }
        }

        if (alreadyInList) {
            String updateSql = "UPDATE stocklistHasStock SET shares = shares + ? " +
                               "WHERE stocklistId = ? AND symbol = ?";
            try (PreparedStatement stmt = conn.prepareStatement(updateSql)) {
                stmt.setInt(1, shares);
                stmt.setInt(2, stocklistId);
                stmt.setString(3, symbol);
                stmt.executeUpdate();
            }
        } else {
            String insertSql = "INSERT INTO stocklistHasStock (stocklistId, symbol, shares) VALUES (?, ?, ?)";
            try (PreparedStatement stmt = conn.prepareStatement(insertSql)) {
                stmt.setInt(1, stocklistId);
                stmt.setString(2, symbol);
                stmt.setInt(3, shares);
                stmt.executeUpdate();
            }
        }
        System.out.println("Added " + shares + " " + symbol + " to list " + stocklistId + ".");
    }

    // REVome
    public void removeStock(int stocklistId, String symbol) throws SQLException {
        if (!isOwner(stocklistId)) {
            System.out.println("You can only edit stock lists you created.");
            return;
        }
        String sql = "DELETE FROM stocklistHasStock WHERE stocklistId = ? AND symbol = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setString(2, symbol);
            if (stmt.executeUpdate() == 0) {
                System.out.println(symbol + " is not in this list.");
            } else {
                System.out.println("Removed " + symbol + " from list " + stocklistId + ".");
            }
        }
    }

    // stocklist visibility
    public void setPublic(int stocklistId, boolean makePublic) throws SQLException {
        if (!isOwner(stocklistId)) {
            System.out.println("You can only change stock lists you created.");
            return;
        }
        String sql = "UPDATE Stocklist SET isPublic = ? WHERE stocklistId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setBoolean(1, makePublic);
            stmt.setInt(2, stocklistId);
            stmt.executeUpdate();
        }
        System.out.println("List " + stocklistId + " is now " + (makePublic ? "public." : "not public."));
    }

    public void shareWithFriend(int stocklistId, String friendUsername) throws SQLException {
        if (!isOwner(stocklistId)) {
            System.out.println("You can't share stock lists you didn't create.");
            return;
        }
        CurrentUser friend = findUser(friendUsername);
        if (friend == null) {
            System.out.println("Can't find user named " + friendUsername + ".");
            return;
        }
        if (friend.userId == user.userId) {
            System.out.println("You own this list.");
            return;
        }
        if (!areFriends(friend)) {
            System.out.println("You can only share with friends.");
            return;
        }

        // Already shared?
        String findSql = "SELECT stocklistId FROM canViewStocklist " +
                         "WHERE stocklistId = ? AND userId = ? AND email = ?";
        try (PreparedStatement stmt = conn.prepareStatement(findSql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, friend.userId);
            stmt.setString(3, friend.email);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    System.out.println("Already shared with " + friendUsername + ".");
                    return;
                }
            }
        }

        String insertSql = "INSERT INTO canViewStocklist (userId, email, stocklistId) VALUES (?, ?, ?)";
        try (PreparedStatement stmt = conn.prepareStatement(insertSql)) {
            stmt.setInt(1, friend.userId);
            stmt.setString(2, friend.email);
            stmt.setInt(3, stocklistId);
            stmt.executeUpdate();
        }
        System.out.println("Shared list " + stocklistId + " with " + friendUsername + ".");
    }

    public void unshare(int stocklistId, String friendUsername) throws SQLException {
        if (!isOwner(stocklistId)) {
            System.out.println("You can only change stock lists you created.");
            return;
        }
        CurrentUser friend = findUser(friendUsername);
        if (friend == null) {
            System.out.println("No user named " + friendUsername + ".");
            return;
        }
        String sql = "DELETE FROM canViewStocklist WHERE stocklistId = ? AND userId = ? AND email = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, friend.userId);
            stmt.setString(3, friend.email);
            if (stmt.executeUpdate() == 0) {
                System.out.println("List " + stocklistId + " was not shared with " + friendUsername + ".");
            } else {
                System.out.println("Stopped sharing list " + stocklistId + " with " + friendUsername + ".");
            }
        }
    }

    // List all the stocklists that are accessible to current user

    public void listAccessible() throws SQLException {
        System.out.println("\nMy stock lists:");
        String mineSql = "SELECT s.stocklistId, s.stocklistName, s.isPublic " +
                         "FROM Stocklist s " +
                         "JOIN ownsStocklist o ON o.stocklistId = s.stocklistId " +
                         "WHERE o.userId = ? AND o.email = ? " +
                         "ORDER BY s.stocklistId";
        try (PreparedStatement stmt = conn.prepareStatement(mineSql)) {
            stmt.setInt(1, user.userId);
            stmt.setString(2, user.email);
            try (ResultSet rs = stmt.executeQuery()) {
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    int id = rs.getInt("stocklistId");
                    String visibility;
                    if (rs.getBoolean("isPublic")) {
                        visibility = "public";
                    } else if (countShares(id) > 0) {
                        visibility = "shared";
                    } else {
                        visibility = "private";
                    }
                    System.out.printf("  [%d] %-20s (%s)%n", id, rs.getString("stocklistName"), visibility);
                }
                if (!any) System.out.println("  (none)");
            }
        }

        System.out.println("Shared with me:");
        String sharedSql = "SELECT s.stocklistId, s.stocklistName, u.username " +
                           "FROM Stocklist s " +
                           "JOIN canViewStocklist c ON c.stocklistId = s.stocklistId " +
                           "JOIN ownsStocklist o ON o.stocklistId = s.stocklistId " +
                           "JOIN Users u ON u.userId = o.userId AND u.email = o.email " +
                           "WHERE c.userId = ? AND c.email = ? AND s.isPublic = FALSE " +
                           "ORDER BY s.stocklistId";
        try (PreparedStatement stmt = conn.prepareStatement(sharedSql)) {
            stmt.setInt(1, user.userId);
            stmt.setString(2, user.email);
            try (ResultSet rs = stmt.executeQuery()) {
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    System.out.printf("  [%d] %-20s by %s (shared)%n", rs.getInt("stocklistId"),
                            rs.getString("stocklistName"), rs.getString("username"));
                }
                if (!any) System.out.println("  (none)");
            }
        }

        System.out.println("Public lists:");
        String publicSql = "SELECT s.stocklistId, s.stocklistName, u.username " +
                           "FROM Stocklist s " +
                           "JOIN ownsStocklist o ON o.stocklistId = s.stocklistId " +
                           "JOIN Users u ON u.userId = o.userId AND u.email = o.email " +
                           "WHERE s.isPublic = TRUE " +
                           "AND NOT (o.userId = ? AND o.email = ?) " +
                           "ORDER BY s.stocklistId";
        try (PreparedStatement stmt = conn.prepareStatement(publicSql)) {
            stmt.setInt(1, user.userId);
            stmt.setString(2, user.email);
            try (ResultSet rs = stmt.executeQuery()) {
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    System.out.printf("  [%d] %-20s by %s (public)%n", rs.getInt("stocklistId"),
                            rs.getString("stocklistName"), rs.getString("username"));
                }
                if (!any) System.out.println("  (none)");
            }
        }
    }

    // Viewing stocks in a stocklist
    public void viewStocklist(int stocklistId) throws SQLException {
        if (!canAccess(stocklistId)) {
            System.out.println("Stock list not found.");
            return;
        }

        String nameSql = "SELECT stocklistName FROM Stocklist WHERE stocklistId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(nameSql)) {
            stmt.setInt(1, stocklistId);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                System.out.println("\nStock list: " + rs.getString("stocklistName"));
            }
        }

        String sql = "SELECT symbol, shares FROM stocklistHasStock WHERE stocklistId = ? ORDER BY symbol";
        double total = 0;
        System.out.printf("%-8s %8s %12s %14s%n", "Symbol", "Shares", "Last close", "Value");
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            try (ResultSet rs = stmt.executeQuery()) {
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    String symbol = rs.getString("symbol");
                    int shares = rs.getInt("shares");
                    Double close = stocks.getLastClose(symbol);
                    if (close == null) {
                        System.out.printf("%-8s %8d %12s %14s%n", symbol, shares, "n/a", "n/a");
                    } else {
                        double value = close * shares;
                        total += value;
                        System.out.printf("%-8s %8d %12.2f %14.2f%n", symbol, shares, close, value);
                    }
                }
                if (!any) System.out.println("(no stocks)");
            }
        }
        System.out.printf("Total value: $%.2f%n", total);
    }

}