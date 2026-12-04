package cs.toronto.edu.Stocklist;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Stock.StockService;

public class StocklistService{
    public record StocklistSummary(int id, String name, String owner, String visibility, boolean owned) { }
    public record StocklistHolding(String symbol, int shares, Double lastClose, Double marketValue) { }
    public record StocklistDetails(int id, String name, List<StocklistHolding> holdings, double total) {
        public StocklistDetails { holdings = List.copyOf(holdings); }
    }
    public record OperationResult(boolean success, String message) { }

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

    public OperationResult deleteStocklist(int stocklistId) throws SQLException {
        if (!isOwner(stocklistId)) {
            return new OperationResult(false, "You can only delete stock lists you created.");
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
            return new OperationResult(true, "Deleted stock list " + stocklistId + ".");
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // ------- ADDING and REMOVING STOCKS ---------------------------------,./!@#$%^&*()(*&^%$#@#$%^&*(*&^%$#@#$%^&*(*&^%$#)))
    public OperationResult addStock(int stocklistId, String symbol, int shares) throws SQLException {
        if (shares <= 0) {
            return new OperationResult(false, "Shares must be positive.");
        }
        if (!isOwner(stocklistId)) {
            return new OperationResult(false, "You can only edit stock lists you created.");
        }
        if (!stocks.stockExists(symbol)) {
            return new OperationResult(false, "Unknown stock " + symbol + ".");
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
        return new OperationResult(true, "Added " + shares + " " + symbol + " to list " + stocklistId + ".");
    }

    // REVome
    public OperationResult removeStock(int stocklistId, String symbol) throws SQLException {
        if (!isOwner(stocklistId)) {
            return new OperationResult(false, "You can only edit stock lists you created.");
        }
        String sql = "DELETE FROM stocklistHasStock WHERE stocklistId = ? AND symbol = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setString(2, symbol);
            if (stmt.executeUpdate() == 0) {
                return new OperationResult(false, symbol + " is not in this list.");
            } else {
                return new OperationResult(true, "Removed " + symbol + " from list " + stocklistId + ".");
            }
        }
    }

    // stocklist visibility
    public OperationResult setPublic(int stocklistId, boolean makePublic) throws SQLException {
        if (!isOwner(stocklistId)) {
            return new OperationResult(false, "You can only change stock lists you created.");
        }
        String sql = "UPDATE Stocklist SET isPublic = ? WHERE stocklistId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setBoolean(1, makePublic);
            stmt.setInt(2, stocklistId);
            stmt.executeUpdate();
        }
        return new OperationResult(true, "List " + stocklistId + " is now " + (makePublic ? "public." : "not public."));
    }

    public OperationResult shareWithFriend(int stocklistId, String friendUsername) throws SQLException {
        if (!isOwner(stocklistId)) {
            return new OperationResult(false, "You can't share stock lists you didn't create.");
        }
        CurrentUser friend = findUser(friendUsername);
        if (friend == null) {
            return new OperationResult(false, "Can't find user named " + friendUsername + ".");
        }
        if (friend.userId == user.userId) {
            return new OperationResult(false, "You own this list.");
        }
        if (!areFriends(friend)) {
            return new OperationResult(false, "You can only share with friends.");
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
                    return new OperationResult(false, "Already shared with " + friendUsername + ".");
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
        return new OperationResult(true, "Shared list " + stocklistId + " with " + friendUsername + ".");
    }

    public OperationResult unshare(int stocklistId, String friendUsername) throws SQLException {
        if (!isOwner(stocklistId)) {
            return new OperationResult(false, "You can only change stock lists you created.");
        }
        CurrentUser friend = findUser(friendUsername);
        if (friend == null) {
            return new OperationResult(false, "No user named " + friendUsername + ".");
        }
        String sql = "DELETE FROM canViewStocklist WHERE stocklistId = ? AND userId = ? AND email = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, friend.userId);
            stmt.setString(3, friend.email);
            if (stmt.executeUpdate() == 0) {
                return new OperationResult(false, "List " + stocklistId + " was not shared with " + friendUsername + ".");
            } else {
                return new OperationResult(true, "Stopped sharing list " + stocklistId + " with " + friendUsername + ".");
            }
        }
    }

    // List all the stocklists that are accessible to current user

    public List<StocklistSummary> getAccessibleStocklists() throws SQLException {
        List<StocklistSummary> lists = new ArrayList<>();
        String mineSql = "SELECT s.stocklistId, s.stocklistName, s.isPublic " +
                         "FROM Stocklist s " +
                         "JOIN ownsStocklist o ON o.stocklistId = s.stocklistId " +
                         "WHERE o.userId = ? AND o.email = ? " +
                         "ORDER BY s.stocklistId";
        try (PreparedStatement stmt = conn.prepareStatement(mineSql)) {
            stmt.setInt(1, user.userId);
            stmt.setString(2, user.email);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    int id = rs.getInt("stocklistId");
                    String visibility;
                    if (rs.getBoolean("isPublic")) {
                        visibility = "public";
                    } else if (countShares(id) > 0) {
                        visibility = "shared";
                    } else {
                        visibility = "private";
                    }
                    lists.add(new StocklistSummary(id, rs.getString("stocklistName"), user.username, visibility, true));
                }
            }
        }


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
                while (rs.next()) {
                    lists.add(new StocklistSummary(rs.getInt("stocklistId"), rs.getString("stocklistName"), rs.getString("username"), "shared", false));
                }
            }
        }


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
                while (rs.next()) {
                    lists.add(new StocklistSummary(rs.getInt("stocklistId"), rs.getString("stocklistName"), rs.getString("username"), "public", false));
                }
            }
        }
        return List.copyOf(lists);
    }

    public void listAccessible() throws SQLException {
        List<StocklistSummary> lists = getAccessibleStocklists();
        printGroup(lists, "\nMy stock lists:", "owned");
        printGroup(lists, "Shared with me:", "shared");
        printGroup(lists, "Public lists:", "public");
    }

    private void printGroup(List<StocklistSummary> lists, String heading, String group) {
        System.out.println(heading);
        boolean any = false;
        for (StocklistSummary list : lists) {
            if (group.equals("owned") ? list.owned() : !list.owned() && group.equals(list.visibility())) {
                any = true;
                if (list.owned()) System.out.printf("  [%d] %-20s (%s)%n", list.id(), list.name(), list.visibility());
                else System.out.printf("  [%d] %-20s by %s (%s)%n", list.id(), list.name(), list.owner(), list.visibility());
            }
        }
        if (!any) System.out.println("  (none)");
    }

    // Viewing stocks in a stocklist
    public Optional<StocklistDetails> getStocklist(int stocklistId) throws SQLException {
        if (!canAccess(stocklistId)) return Optional.empty();
        String name;
        String nameSql = "SELECT stocklistName FROM Stocklist WHERE stocklistId = ?";
        try (PreparedStatement stmt = conn.prepareStatement(nameSql)) {
            stmt.setInt(1, stocklistId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                name = rs.getString("stocklistName");
            }
        }
        String sql = "SELECT symbol, shares FROM stocklistHasStock WHERE stocklistId = ? ORDER BY symbol";
        double total = 0;
        List<StocklistHolding> holdings = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String symbol = rs.getString("symbol");
                    int shares = rs.getInt("shares");
                    Double close = stocks.getLastClose(symbol);
                    Double value = close == null ? null : close * shares;
                    if (value != null) total += value;
                    holdings.add(new StocklistHolding(symbol, shares, close, value));
                }
            }
        }
        return Optional.of(new StocklistDetails(stocklistId, name, holdings, total));
    }

    public void viewStocklist(int stocklistId) throws SQLException {
        Optional<StocklistDetails> result = getStocklist(stocklistId);
        if (result.isEmpty()) {
            System.out.println("Stock list not found.");
            return;
        }
        StocklistDetails details = result.get();
        System.out.println("\nStock list: " + details.name());
        System.out.printf("%-8s %8s %12s %14s%n", "Symbol", "Shares", "Last close", "Value");
        for (StocklistHolding holding : details.holdings()) {
            if (holding.lastClose() == null) {
                System.out.printf("%-8s %8d %12s %14s%n", holding.symbol(), holding.shares(), "n/a", "n/a");
            } else {
                System.out.printf("%-8s %8d %12.2f %14.2f%n", holding.symbol(), holding.shares(), holding.lastClose(), holding.marketValue());
            }
        }
        if (details.holdings().isEmpty()) System.out.println("(no stocks)");
        System.out.printf("Total value: $%.2f%n", details.total());
    }
}
