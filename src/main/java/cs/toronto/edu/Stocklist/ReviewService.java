package cs.toronto.edu.Stocklist;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import cs.toronto.edu.Auth.CurrentUser;

public class ReviewService {
    private final Connection conn;
    private final CurrentUser user;
    private final StocklistService lists;

    public ReviewService(Connection conn, CurrentUser user) {
        this.conn = conn;
        this.user = user;
        this.lists = new StocklistService(conn, user);
    }

        public void writeReview(int stocklistId, String text) throws SQLException {
        if (!lists.canAccess(stocklistId)) {
            System.out.println("Stock list not found.");
            return;
        }
        if (text.isEmpty()) {
            System.out.println("Review cannot be empty.");
            return;
        }
        if (text.length() > 4000) {
            System.out.println("Review must be 4000 characters or less.");
            return;
        }

        // checks if current user already made a review for the stocklist
        String findSql = "SELECT content FROM Reviews WHERE stocklistId = ? AND userId = ? AND email = ?";
        boolean alreadyReviewed;
        try (PreparedStatement stmt = conn.prepareStatement(findSql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, user.userId);
            stmt.setString(3, user.email);
            try (ResultSet rs = stmt.executeQuery()) {
                alreadyReviewed = rs.next();
            }
        }

        if (alreadyReviewed) {
            String updateSql = "UPDATE Reviews SET content = ?, modifiedAt = now() " +
                               "WHERE stocklistId = ? AND userId = ? AND email = ?";
            try (PreparedStatement stmt = conn.prepareStatement(updateSql)) {
                stmt.setString(1, text);
                stmt.setInt(2, stocklistId);
                stmt.setInt(3, user.userId);
                stmt.setString(4, user.email);
                stmt.executeUpdate();
            }
            System.out.println("Review updated.");
        } else {
            String insertSql = "INSERT INTO Reviews (userId, email, stocklistId, content) VALUES (?, ?, ?, ?)";
            try (PreparedStatement stmt = conn.prepareStatement(insertSql)) {
                stmt.setInt(1, user.userId);
                stmt.setString(2, user.email);
                stmt.setInt(3, stocklistId);
                stmt.setString(4, text);
                stmt.executeUpdate();
            }
            System.out.println("Review posted.");
        }
    }

    // Owner can see all reviews, public lists anyone can see reviews
    // shared private lists only, users can only see their own reviews
    public void viewReviews(int stocklistId) throws SQLException {
        if (!lists.canAccess(stocklistId)) {
            System.out.println("Stock list not found.");
            return;
        }

        String sql;
        boolean seeAll = lists.isPublic(stocklistId) || lists.isOwner(stocklistId);

        if (seeAll) {
            // Public list, or I created it: every review
            sql = "SELECT u.username, r.content, r.createdAt, r.modifiedAt " +
                  "FROM Reviews r " +
                  "JOIN Users u ON u.userId = r.userId AND u.email = r.email " +
                  "WHERE r.stocklistId = ? " +
                  "ORDER BY r.createdAt";
        } else {
            // Shared with me but not public: only my own review
            sql = "SELECT u.username, r.content, r.createdAt, r.modifiedAt " +
                  "FROM Reviews r " +
                  "JOIN Users u ON u.userId = r.userId AND u.email = r.email " +
                  "WHERE r.stocklistId = ? AND r.userId = ? AND r.email = ? " +
                  "ORDER BY r.createdAt";
        }

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            if (!seeAll) {
                stmt.setInt(2, user.userId);
                stmt.setString(3, user.email);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    System.out.println("\n" + rs.getString("username") + " wrote on " + rs.getTimestamp("createdAt") + ":");
                    if (!rs.getTimestamp("createdAt").equals(rs.getTimestamp("modifiedAt"))) {
                        System.out.println("(edited " + rs.getTimestamp("modifiedAt") + ")");
                    }
                    System.out.println(rs.getString("content"));
                }
                if (!any) System.out.println("No reviews to show.");
            }
        }
    }


    // Delet current user's review on a stocklist if exists
    public void deleteMyReview(int stocklistId) throws SQLException {
        String sql = "DELETE FROM Reviews WHERE stocklistId = ? AND userId = ? AND email = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, user.userId);
            stmt.setString(3, user.email);
            if (stmt.executeUpdate() == 0) {
                System.out.println("You have no review on this list.");
            } else {
                System.out.println("Your review was deleted.");
            }
        }
    }

    // Owner of stocklist deleting a review
    // taked in reviewer Username to get userId and email as
    // primary key of review is stocklistid userId and email
    public void deleteReviewOnMyList(int stocklistId, String reviewerUsername) throws SQLException {
        if (!lists.isOwner(stocklistId)) {
            System.out.println("You can only remove reviews from lists you created.");
            return;
        }
        CurrentUser reviewer = lists.findUser(reviewerUsername);
        if (reviewer == null) {
            System.out.println("No user named " + reviewerUsername + ".");
            return;
        }
        String sql = "DELETE FROM Reviews WHERE stocklistId = ? AND userId = ? AND email = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, reviewer.userId);
            stmt.setString(3, reviewer.email);
            if (stmt.executeUpdate() == 0) {
                System.out.println(reviewerUsername + " has no review on this list.");
            } else {
                System.out.println("Removed " + reviewerUsername + "'s review.");
            }
        }
    }
}

    