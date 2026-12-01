package cs.toronto.edu;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Scanner;
import java.sql.Statement;

public class Register {
    public void registerUser(Connection conn, Scanner scan){
        System.out.print("Enter username: ");
        String username = scan.nextLine().trim();
        System.out.print("Enter email: ");
        String email = scan.nextLine().trim();
        System.out.print("ENter Password: ");
        String password = scan.nextLine().trim();

        String sql ="INSERT INTO Users (uername, email, password) VALUES (?, ?, ?) RETURNING userId";

        try{
            PreparedStatement stmt = conn.prepareStatement(sql);
            stmt.setString(1, username);
            stmt.setString(2, email);
            stmt.setString(3, password);
            ResultSet rs = stmt.executeQuery();
            if(rs.next()){
                int userId = rs.getInt("userId");
            }

            rs.close();
            stmt.close();
            System.out.println("User registered with userId: " + userId);
            return userId;
        } catch (SQLException e) {
            System.out.println("Registration failed: " + e.getMessage());
            return -1;
    }
}