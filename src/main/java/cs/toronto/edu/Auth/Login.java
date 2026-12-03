package cs.toronto.edu.Auth;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Scanner;

public class Login {
    private final Connection conn;
    private final Scanner scanner;
    private Integer userId;
    private String email;

    private CurrentUser currentUser;
    public CurrentUser getCurrentUser() {
        return currentUser;
    }
    public Login(Connection conn, Scanner scanner) {
        this.conn = conn;
        this.scanner = scanner;
    }

    // Return true after a successful login, or false when the user quits.
    public boolean run() throws SQLException {
        currentUser = null;
        userId = null;
        email = null;

        while (true) {
            showMenu();

            if (!scanner.hasNextLine()) {
                return false;
            }

            String option = scanner.nextLine().trim();
            switch (option) {
                case "q":
                    System.out.println("\nQuitting ... ");
                    return false;
                case "1":
                case "2":
                    if ("2".equals(option)) {
                        System.out.println("Register an account");
                    }
                    String username = readInput("\nEnter Username: ");
                    if (username == null) {
                        return false;
                    }

                    String password = readInput("Enter Password: ");
                    if (password == null) {
                        return false;
                    }

                    if ("1".equals(option)) {
                        if (authenticate(username, password)) {
                            return true;
                        }
                    } else {
                        String email = readInput("Enter email: ");
                        if (email == null) {
                            return false;
                        }
                        Register.registerUser(conn, username, email, password);
                    }
                    break;
                default:
                    System.out.println("\n\nInvalid option");
            }
        }
    }

    public int getUserId() {
        if (userId == null) {
            throw new IllegalStateException("No user is signed in");
        }
        return userId;
    }

    public String getEmail() {
        if (userId == null) {
            throw new IllegalStateException("No user is signed in");
        }
        return email;
    }

    private String readInput(String prompt) {
        System.out.println(prompt);
        return scanner.hasNextLine() ? scanner.nextLine().trim() : null;
    }

    private boolean authenticate(String username, String password) throws SQLException {
        String sql = "SELECT userId, email, username FROM Users WHERE username = ? AND passwordHash = ?";

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, username);
            stmt.setString(2, password);

            try (ResultSet accounts = stmt.executeQuery()) {
                if (accounts.next()) {

                    currentUser = new CurrentUser(accounts.getInt("userId"), accounts.getString("email"), accounts.getString("username"));
                    System.out.println("\n\nLogging in: " + currentUser.username);
                    userId = accounts.getInt("userId");
                    email = accounts.getString("email");
                    System.out.println("\n\nLogging in: " + accounts.getString("username"));
                    return true;
                }
            }
        }

        System.out.println("\nUsername or Password Incorrect");
        return false;
    }

    private static void showMenu() {
        System.out.println("\n\nWelcome to Stock-X");
        System.out.println("1. Log in");
        System.out.println("2. Register an account");
        System.out.println("q: quit");
    }
}
