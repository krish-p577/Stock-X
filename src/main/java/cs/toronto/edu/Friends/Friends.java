package cs.toronto.edu.Friends;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Scanner;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Friends.FriendsService.FriendRequest;

public class Friends {
    private final FriendsService service;
    private final Scanner scanner;

    public Friends(Connection conn, Scanner scanner, int userId, String email) {
        this.service = new FriendsService(conn, new CurrentUser(userId, email, ""));
        this.scanner = scanner;
        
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
        System.out.println(service.sendRequest(username, receiverEmail).message());
    }


    private void viewReceivedRequests() throws SQLException {
        while (true) {
            List<FriendRequest> requests = service.getReceivedRequests();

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

            System.out.println(service.respondToRequest(request.requesterId(), request.requesterEmail(),
                    "accepted".equals(status)).message());
            return;
        }
    }

    private void viewCurrentFriends() throws SQLException {
        System.out.println("\nCurrent Friends");
        List<FriendsService.Friend> friends = service.getFriends();
        for (int i = 0; i < friends.size(); i++) {
            FriendsService.Friend friend = friends.get(i);
            System.out.printf("%d. %s (%s)%n", i + 1, friend.username(), friend.email());
        }
        if (friends.isEmpty()) System.out.println("You have no current friends.");
        System.out.println();
    }

    private static void showMenu() {
        System.out.println("Friends Menu");
        System.out.println("1. Send a friend request");
        System.out.println("2. View received friend requests");
        System.out.println("3. View current friends");
        System.out.println("q. Back to main menu");
    }
}
