package cs.toronto.edu.Friends;

import cs.toronto.edu.Auth.CurrentUser;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** Friendship operations shared by the CLI and web UI. */
public class FriendsService {
    public record FriendRequest(int requesterId, String requesterEmail, String username, Timestamp sentAt) { }
    public record Friend(int userId, String username, String email) { }
    public record OperationResult(boolean success, String message) { }

    private final Connection conn;
    private final int userId;
    private final String email;

    public FriendsService(Connection conn, CurrentUser user) {
        this.conn = conn;
        this.userId = user.userId;
        this.email = user.email;
    }

    public OperationResult sendRequest(String username, String receiverEmail) throws SQLException {
        if (username.isEmpty() || receiverEmail.isEmpty()) {
            return new OperationResult(false, "Username and email are required.");
        }

        //check if user exists

        int receiverId;
        String checkUser = "SELECT userId FROM users WHERE username=? AND email=?";
        try (PreparedStatement request = conn.prepareStatement(checkUser)){
            request.setString(1, username);
            request.setString(2, receiverEmail);

            try (ResultSet foundUser = request.executeQuery()) {
                if (!foundUser.next()) {
                    return new OperationResult(false, "No user found");
                }
                receiverId = foundUser.getInt("userId");
                if (foundUser.next()) {
                    return new OperationResult(false, "Multiple users match that username and email; request not sent.");
                }
            }
        }

        

        if (receiverId == userId && receiverEmail.equals(this.email)) {
            return new OperationResult(false, "You cannot send a friend request to yourself.");
        }

        // Check for an existing friendship or pending request in either direction.
        String checkRelationship = "SELECT requesterId, requesterEmail, status FROM Friends WHERE "
                + "(requesterId = ? AND requesterEmail = ? AND receiverId = ? AND receiverEmail = ?) OR "
                + "(requesterId = ? AND requesterEmail = ? AND receiverId = ? AND receiverEmail = ?)";
        try (PreparedStatement request = conn.prepareStatement(checkRelationship)) {
            request.setInt(1, userId);
            request.setString(2, this.email);
            request.setInt(3, receiverId);
            request.setString(4, receiverEmail);
            request.setInt(5, receiverId);
            request.setString(6, receiverEmail);
            request.setInt(7, userId);
            request.setString(8, this.email);

            try (ResultSet relationship = request.executeQuery()) {
                while (relationship.next()) {
                    String status = relationship.getString("status");
                    if ("accepted".equals(status)) {
                        return new OperationResult(false, "You are already friends with this user.");
                    }
                    if ("pending".equals(status)) {
                        if (relationship.getInt("requesterId") == userId
                                && this.email.equals(relationship.getString("requesterEmail"))) {
                            return new OperationResult(false, "You already have a pending request to this user.");
                        } else {
                            return new OperationResult(false, "This user has already sent you a request. View your received requests.");
                        }
                    }
                }
            }
        }

        // Reuse a declined outgoing request rather than violating the composite primary key.
        String sendRequest = "INSERT INTO Friends "
                + "(requesterId, requesterEmail, receiverId, receiverEmail, status, timestamp) "
                + "VALUES (?, ?, ?, ?, 'pending', CURRENT_TIMESTAMP) "
                + "ON CONFLICT (requesterId, requesterEmail, receiverId, receiverEmail) "
                + "DO UPDATE SET status = 'pending', timestamp = CURRENT_TIMESTAMP "
                + "WHERE Friends.status = 'declined'";
        try (PreparedStatement request = conn.prepareStatement(sendRequest)) {
            request.setInt(1, userId);
            request.setString(2, this.email);
            request.setInt(3, receiverId);
            request.setString(4, receiverEmail);
            if (request.executeUpdate() == 1) {
                return new OperationResult(true, "Friend request sent to " + username + ".");
            } else {
                return new OperationResult(false, "Friend request not sent: a relationship already exists.");
            }
        }
    }

    public List<FriendRequest> getReceivedRequests() throws SQLException {
        String sql = "SELECT f.requesterId, f.requesterEmail, u.username, f.timestamp FROM Friends f "
                + "JOIN Users u ON u.userId = f.requesterId AND u.email = f.requesterEmail "
                + "WHERE f.receiverId = ? AND f.receiverEmail = ? AND f.status = 'pending' "
                + "ORDER BY f.timestamp ASC NULLS LAST, f.requesterId, f.requesterEmail";

        List<FriendRequest> requests = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setString(2, email);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    requests.add(new FriendRequest(rows.getInt("requesterId"),
                            rows.getString("requesterEmail"), rows.getString("username"),
                            rows.getTimestamp("timestamp")));
                }
            }
        }

        return List.copyOf(requests);
    }

    public OperationResult respondToRequest(int requesterId, String requesterEmail, boolean accept) throws SQLException {
        String status = accept ? "accepted" : "declined";
        String sql = "UPDATE Friends SET status = ? WHERE requesterId = ? AND requesterEmail = ? "
                + "AND receiverId = ? AND receiverEmail = ? AND status = 'pending'";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setString(1, status);
            statement.setInt(2, requesterId);
            statement.setString(3, requesterEmail);
            statement.setInt(4, userId);
            statement.setString(5, email);
            if (statement.executeUpdate() == 1) {
                return new OperationResult(true, "Friend request " + status + ".");
            } else {
                return new OperationResult(false, "This request is no longer pending. Refreshing received requests.");
            }
        }
    }

    public List<Friend> getFriends() throws SQLException {
        // UNION lists each friend once even if accepted rows exist in both directions.
        String sql = "SELECT u.userId, u.username, u.email FROM Friends f "
                + "JOIN Users u ON u.userId = f.receiverId AND u.email = f.receiverEmail "
                + "WHERE f.requesterId = ? AND f.requesterEmail = ? AND f.status = 'accepted' "
                + "UNION "
                + "SELECT u.userId, u.username, u.email FROM Friends f "
                + "JOIN Users u ON u.userId = f.requesterId AND u.email = f.requesterEmail "
                + "WHERE f.receiverId = ? AND f.receiverEmail = ? AND f.status = 'accepted' "
                + "ORDER BY username, email, userId";

        List<Friend> result = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setString(2, email);
            statement.setInt(3, userId);
            statement.setString(4, email);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(new Friend(rows.getInt("userId"), rows.getString("username"), rows.getString("email")));
            }
        }
        return List.copyOf(result);
    }
}
