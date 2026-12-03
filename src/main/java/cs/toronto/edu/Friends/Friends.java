package cs.toronto.edu.Friends;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Friends {
    private final Connection conn;
    private final Scanner scanner;
    private final int userId;
    private final String email;

    public Friends(Connection conn, Scanner scanner, int userId, String email) {
        this.conn = conn;
        this.scanner = scanner;
        this.userId = userId;
        this.email = email;
        
    }

    public void friendsMenu() throws SQLException {
        while (true) {
            showMenu();

            if (!scanner.hasNextLine()) {
                return;
            }

            switch (scanner.nextLine().trim()) {
                case "1":
                    sendFriendRequest();
                    break;
                case "2":
                    viewReceivedRequests();
                    break;
                case "3":
                    viewCurrentFriends();
                    break;
                case "q":
                    System.out.println("\nReturning to the main menu...\n");
                    return;
                default:
                    System.out.println("\nInvalid option\n");
            }
        }
    }

    private void sendFriendRequest() throws SQLException {
        System.out.println("\nEnter the username of the person to request!\n");

        if (!scanner.hasNextLine()) {
            return;
        }
        String username = scanner.nextLine().trim();

        System.out.println("\nEnter the email of the person to request!\n");
        if (!scanner.hasNextLine()) {
            return;
        }
        String receiverEmail = scanner.nextLine().trim();
        if (username.isEmpty() || receiverEmail.isEmpty()) {
            System.out.println("Username and email are required.");
            return;
        }

        //check if user exists

        int receiverId;
        String checkUser = "SELECT userId FROM users WHERE username=? AND email=?";
        try (PreparedStatement request = conn.prepareStatement(checkUser)){
            request.setString(1, username);
            request.setString(2, receiverEmail);

            try (ResultSet foundUser = request.executeQuery()) {
                if (!foundUser.next()) {
                    System.out.println("No user found");
                    return;
                }
                receiverId = foundUser.getInt("userId");
                if (foundUser.next()) {
                    System.out.println("Multiple users match that username and email; request not sent.");
                    return;
                }
            }
        }

        

        if (receiverId == userId && receiverEmail.equals(this.email)) {
            System.out.println("You cannot send a friend request to yourself.");
            return;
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
                        System.out.println("You are already friends with this user.");
                        return;
                    }
                    if ("pending".equals(status)) {
                        if (relationship.getInt("requesterId") == userId
                                && this.email.equals(relationship.getString("requesterEmail"))) {
                            System.out.println("You already have a pending request to this user.");
                        } else {
                            System.out.println("This user has already sent you a request. View your received requests.");
                        }
                        return;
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
                System.out.println("Friend request sent to " + username + ".");
            } else {
                System.out.println("Friend request not sent: a relationship already exists.");
            }
        }
    }

    // List numbers are temporary menu choices; the stored identity identifies the database row.
    private record FriendRequest(int requesterId, String requesterEmail, String username, Timestamp sentAt) { }

    private void viewReceivedRequests() throws SQLException {
        String sql = "SELECT f.requesterId, f.requesterEmail, u.username, f.timestamp FROM Friends f "
                + "JOIN Users u ON u.userId = f.requesterId AND u.email = f.requesterEmail "
                + "WHERE f.receiverId = ? AND f.receiverEmail = ? AND f.status = 'pending' "
                + "ORDER BY f.timestamp ASC NULLS LAST, f.requesterId, f.requesterEmail";

        while (true) {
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

            if (requests.isEmpty()) {
                System.out.println("\nYou have no pending received friend requests.\n");
                return;
            }

            System.out.println("\nReceived Friend Requests");
            for (int i = 0; i < requests.size(); i++) {
                FriendRequest request = requests.get(i);
                System.out.printf("%d. %s (%s)%n", i + 1, request.username(), request.requesterEmail());
            }
            System.out.println("Choose a request number, or q to return to the friends menu:");
            if (!scanner.hasNextLine()) {
                return;
            }
            String choice = scanner.nextLine().trim();
            if ("q".equals(choice)) {
                return;
            }

            int selection;
            try {
                selection = Integer.parseInt(choice);
            } catch (NumberFormatException e) {
                System.out.println("Invalid request number.");
                continue;
            }
            if (selection < 1 || selection > requests.size()) {
                System.out.println("Invalid request number.");
                continue;
            }

            respondToRequest(requests.get(selection - 1));
            // Refresh after responding so completed requests disappear and new ones can appear.
        }
    }

    private void respondToRequest(FriendRequest request) throws SQLException {
        while (true) {
            System.out.printf("%nFriend request from %s (%s)%n", request.username(), request.requesterEmail());
            System.out.println("Sent at: " + request.sentAt());
            System.out.println("1. Accept");
            System.out.println("2. Decline");
            System.out.println("q. Back to received requests");
            if (!scanner.hasNextLine()) {
                return;
            }

            String status;
            switch (scanner.nextLine().trim()) {
                case "1":
                    status = "accepted";
                    break;
                case "2":
                    status = "declined";
                    break;
                case "q":
                    return;
                default:
                    System.out.println("Invalid option");
                    continue;
            }

            String sql = "UPDATE Friends SET status = ? WHERE requesterId = ? AND requesterEmail = ? "
                    + "AND receiverId = ? AND receiverEmail = ? AND status = 'pending'";
            try (PreparedStatement statement = conn.prepareStatement(sql)) {
                statement.setString(1, status);
                statement.setInt(2, request.requesterId());
                statement.setString(3, request.requesterEmail());
                statement.setInt(4, userId);
                statement.setString(5, email);
                if (statement.executeUpdate() == 1) {
                    System.out.println("Friend request " + status + ".");
                } else {
                    System.out.println("This request is no longer pending. Refreshing received requests.");
                }
            }
            return;
        }
    }

    private void viewCurrentFriends() throws SQLException {
        // UNION lists each friend once even if accepted rows exist in both directions.
        String sql = "SELECT u.userId, u.username, u.email FROM Friends f "
                + "JOIN Users u ON u.userId = f.receiverId AND u.email = f.receiverEmail "
                + "WHERE f.requesterId = ? AND f.requesterEmail = ? AND f.status = 'accepted' "
                + "UNION "
                + "SELECT u.userId, u.username, u.email FROM Friends f "
                + "JOIN Users u ON u.userId = f.requesterId AND u.email = f.requesterEmail "
                + "WHERE f.receiverId = ? AND f.receiverEmail = ? AND f.status = 'accepted' "
                + "ORDER BY username, email, userId";

        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setString(2, email);
            statement.setInt(3, userId);
            statement.setString(4, email);
            try (ResultSet friends = statement.executeQuery()) {
                System.out.println("\nCurrent Friends");
                int count = 0;
                while (friends.next()) {
                    System.out.printf("%d. %s (%s)%n", ++count,
                            friends.getString("username"), friends.getString("email"));
                }
                if (count == 0) {
                    System.out.println("You have no current friends.");
                }
                System.out.println();
            }
        }
    }

    private static void showMenu() {
        System.out.println("Friends Menu");
        System.out.println("1. Send a friend request");
        System.out.println("2. View received friend requests");
        System.out.println("3. View current friends");
        System.out.println("q. Back to main menu");
    }
}
