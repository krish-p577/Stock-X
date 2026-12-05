package cs.toronto.edu.Auth;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/** Authentication operations shared by the CLI and web UI. */
public class AuthService {
    private final Connection conn;

    public AuthService(Connection conn) {
        this.conn = conn;
    }

    public Optional<CurrentUser> authenticate(String username, String password) throws SQLException {
        String sql = "SELECT userId, email, username FROM Users WHERE username = ? AND passwordHash = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, username);
            stmt.setString(2, password);
            try (ResultSet accounts = stmt.executeQuery()) {
                if (accounts.next()) {
                    return Optional.of(new CurrentUser(accounts.getInt("userId"),
                            accounts.getString("email"), accounts.getString("username")));
                }
                return Optional.empty();
            }
        }
    }

    /** Returns false when a unique account constraint is violated. */
    public boolean register(String username, String email, String password) throws SQLException {
        String sql = "INSERT INTO Users (username, email, passwordHash) VALUES (?, ?, ?)";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, username);
            stmt.setString(2, email);
            stmt.setString(3, password);
            stmt.executeUpdate();
            return true;
        } catch (SQLException e) {
            if (!"23505".equals(e.getSQLState())) {
                throw e;
            }
            return false;
        }
    }
}
