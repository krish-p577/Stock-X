package cs.toronto.edu.Auth;

import java.sql.Connection;
import java.sql.SQLException;

public class Register {
    public static void registerUser(Connection conn, String username, String email, String password)
            throws SQLException {
        if (new AuthService(conn).register(username, email, password)) {
            System.out.println("Account Registered Successfully!");
        } else {
            System.out.println("Account Already Exists");
        }
    }
}
