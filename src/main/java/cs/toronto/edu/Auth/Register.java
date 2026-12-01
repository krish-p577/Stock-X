package cs.toronto.edu.Auth;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public class Register {
    public static void registerUser(Connection conn, String username, String email, String password)
            throws SQLException {
        String sql = "INSERT INTO Users (username, email, passwordHash) VALUES (?, ?, ?)";

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, username);
            stmt.setString(2, email);
            stmt.setString(3, password);
            stmt.executeUpdate();
            System.out.println("Account Registered Successfully!");
        } catch (SQLException e) {
            if (!"23505".equals(e.getSQLState())) {
                throw e;
            }
            System.out.println("Account Already Exists");
        }
    }
}
