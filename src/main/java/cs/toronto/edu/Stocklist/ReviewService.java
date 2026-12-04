package cs.toronto.edu.Stocklist;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import cs.toronto.edu.Auth.CurrentUser;

public class ReviewService {
    public record Review(int userId, String email, String username, String content,
                         Timestamp createdAt, Timestamp modifiedAt) { }
    public record OperationResult(boolean success, String message) { }

    private final Connection conn;
    private final CurrentUser user;
    private final StocklistService lists;

    public ReviewService(Connection conn, CurrentUser user) {
        this.conn = conn;
        this.user = user;
        this.lists = new StocklistService(conn, user);
    }

    public OperationResult writeReview(int stocklistId, String text) throws SQLException {
        if (!lists.canAccess(stocklistId)) {
            return new OperationResult(false, "Stock list not found.");
        }
        if (text.isEmpty()) {
            return new OperationResult(false, "Review cannot be empty.");
        }
        if (text.length() > 4000) {
            return new OperationResult(false, "Review must be 4000 characters or less.");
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
            return new OperationResult(true, "Review updated.");
        } else {
            String insertSql = "INSERT INTO Reviews (userId, email, stocklistId, content) VALUES (?, ?, ?, ?)";
            try (PreparedStatement stmt = conn.prepareStatement(insertSql)) {
                stmt.setInt(1, user.userId);
                stmt.setString(2, user.email);
                stmt.setInt(3, stocklistId);
                stmt.setString(4, text);
                stmt.executeUpdate();
            }
            return new OperationResult(true, "Review posted.");
        }
    }

    // Owner can see all reviews, public lists anyone can see reviews
    // shared private lists only, users can only see their own reviews
    public List<Review> getReviews(int stocklistId) throws SQLException {
        if (!lists.canAccess(stocklistId)) {
            return List.of();
        }

        return readVisibleReviews(stocklistId);
    }

    private List<Review> readVisibleReviews(int stocklistId) throws SQLException {
        List<Review> reviews = new ArrayList<>();
        String sql;
        boolean seeAll = lists.isPublic(stocklistId) || lists.isOwner(stocklistId);

        if (seeAll) {
            // Public list, or I created it: every review
            sql = "SELECT r.userId, r.email, u.username, r.content, r.createdAt, r.modifiedAt " +
                  "FROM Reviews r " +
                  "JOIN Users u ON u.userId = r.userId AND u.email = r.email " +
                  "WHERE r.stocklistId = ? " +
                  "ORDER BY r.createdAt";
        } else {
            // Shared with me but not public: only my own review
            sql = "SELECT r.userId, r.email, u.username, r.content, r.createdAt, r.modifiedAt " +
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
                while (rs.next()) {
                    reviews.add(new Review(rs.getInt("userId"), rs.getString("email"),
                            rs.getString("username"), rs.getString("content"),
                            rs.getTimestamp("createdAt"), rs.getTimestamp("modifiedAt")));
                }
            }
        }
        return List.copyOf(reviews);
    }


    // CLI compatibility: printing stays outside the data-returning operation.
    public void viewReviews(int stocklistId) throws SQLException {
        if (!lists.canAccess(stocklistId)) {
            System.out.println("Stock list not found.");
            return;
        }
        List<Review> reviews = readVisibleReviews(stocklistId);
        for (Review review : reviews) {
            System.out.println("\n" + review.username() + " wrote on " + review.createdAt() + ":");
            if (!Objects.equals(review.createdAt(), review.modifiedAt())) {
                System.out.println("(edited " + review.modifiedAt() + ")");
            }
            System.out.println(review.content());
        }
        if (reviews.isEmpty()) System.out.println("No reviews to show.");
    }

    // Delet current user's review on a stocklist if exists
    public OperationResult deleteMyReview(int stocklistId) throws SQLException {
        String sql = "DELETE FROM Reviews WHERE stocklistId = ? AND userId = ? AND email = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, user.userId);
            stmt.setString(3, user.email);
            if (stmt.executeUpdate() == 0) {
                return new OperationResult(false, "You have no review on this list.");
            } else {
                return new OperationResult(true, "Your review was deleted.");
            }
        }
    }

    // Owner of stocklist deleting a review
    // taked in reviewer Username to get userId and email as
    // primary key of review is stocklistid userId and email
    public OperationResult deleteReviewOnMyList(int stocklistId, String reviewerUsername) throws SQLException {
        if (!lists.isOwner(stocklistId)) {
            return new OperationResult(false, "You can only remove reviews from lists you created.");
        }
        CurrentUser reviewer = lists.findUser(reviewerUsername);
        if (reviewer == null) {
            return new OperationResult(false, "No user named " + reviewerUsername + ".");
        }
        String sql = "DELETE FROM Reviews WHERE stocklistId = ? AND userId = ? AND email = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, reviewer.userId);
            stmt.setString(3, reviewer.email);
            if (stmt.executeUpdate() == 0) {
                return new OperationResult(false, reviewerUsername + " has no review on this list.");
            } else {
                return new OperationResult(true, "Removed " + reviewerUsername + "'s review.");
            }
        }
    }
    // Selected-review moderation uses the full reviewer identity, not a display name.
    public OperationResult deleteReviewOnMyList(int stocklistId, int reviewerId, String reviewerEmail)
            throws SQLException {
        if (!lists.isOwner(stocklistId)) {
            return new OperationResult(false, "You can only remove reviews from lists you created.");
        }
        String sql = "DELETE FROM Reviews WHERE stocklistId = ? AND userId = ? AND email = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, stocklistId);
            stmt.setInt(2, reviewerId);
            stmt.setString(3, reviewerEmail);
            return stmt.executeUpdate() == 0
                    ? new OperationResult(false, "The selected review no longer exists.")
                    : new OperationResult(true, "Selected review removed.");
        }
    }
}
