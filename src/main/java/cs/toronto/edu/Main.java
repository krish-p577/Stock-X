package cs.toronto.edu;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Scanner;

public class Main {

    public static boolean loggedin = false;

    public static void main(String[] args) {
        Connection conn = null;
        Statement stmt = null;
        Scanner scanner = new Scanner(System.in);

        

        try {
            // 
            // Register the PostgreSQL driver
            Class.forName("org.postgresql.Driver");

            //
            // Connect to the database
            conn = DriverManager.getConnection("jdbc:postgresql://127.0.0.1:5433/mydb", "postgres", "postgres");
            System.out.println("Opened database successfully");

            //
            // Create a statement object
            stmt = conn.createStatement();

            // start user loop
            while (true){
                if (loggedin){
                    runMenu(conn, scanner);
                }
                else{
                    loginMenu(conn, scanner);

            }}







            //
            // Create SQL statement to insert a tuple
            //
            //
            // String sqlInsert = "INSERT INTO testtbl (name, value) " +
            //     "VALUES ('world', 1024);";
            // stmt.executeUpdate(sqlInsert);
            // System.out.println("Tuple inserted successfully");

            // //
            // // Create SQL statement to query all tuples
            // //
            // //
            // String sqlSelect = "SELECT name, value FROM testtbl;";
            // ResultSet rs = stmt.executeQuery(sqlSelect);

            // //
            // // Print the queried tuples
            // //
            // //
            // System.out.println("Table testtbl contains the following tuples:\nname \tvalue");
            // while (rs.next()) {
            //     String name = rs.getString("name");
            //     int value = rs.getInt("value");
            //     System.out.println(name + " \t" + value);
            // }
            // rs.close();
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println(e.getClass().getName() + ": " + e.getMessage());
            System.exit(1);
        } finally {
            try {
                if (stmt != null) stmt.close();
                if (conn != null) conn.close();
            
                System.out.println("Disconnected from the database");
            } catch (SQLException e) {
                e.printStackTrace();
            }
        }
    }

    private static void runMenu(Connection con, Scanner scanner){
        boolean running = true;
            while (running) {
                showMenu();

                if (!scanner.hasNextLine()){
                    return;
                }


                String option = scanner.nextLine().trim();

                switch(option){
                    case "q" : 
                        System.out.println("\n\nQuitting ... ");
                        return;
                    case "1": 
                        System.out.println("\n\nOption 1");
                        break;
                    case "2":
                        System.out.println("\n\nOption 2");
                        break;
                    case "3":
                        System.out.println("\nLogging out!");
                        loggedin = false;
                        return;
                    default:
                        System.out.println("\n\nInvalid option");
                }



            }
    }

    public static void loginMenu(Connection conn, Scanner scanner) throws SQLException{
        while (true){
            loginMenu();
            PreparedStatement stmt;

            String username;
            String password;
            String email; 

            if (!scanner.hasNextLine()){
                    return;
                }

                String option = scanner.nextLine().trim();

                switch(option){
                    case "q" : 
                        System.out.println("\nQuitting ... ");
                        loggedin = false;
                        return;
                    case "1": 
                        System.out.println("\nEnter Username: ");
                        username = scanner.nextLine().trim();
                        System.out.println("Enter Password: ");
                        password = scanner.nextLine().trim();

                        String sqlSelect = "SELECT username FROM Users WHERE" + 
                        " username=? AND passwordHASH=?";

                        try (PreparedStatement registerstmt = conn.prepareStatement(sqlSelect)) {
                            registerstmt.setString(1, username);    
                            registerstmt.setString(2, password);

                            try (ResultSet accounts = registerstmt.executeQuery()) {
                                if (accounts.next()) {
                                    String name = accounts.getString("username");
                                    System.out.println("\n\nLogging in: " + name);
                                    loggedin = true;
                                    return;
                                } else {
                                    System.out.println("\nUsername or Password Incorrect");
                                }
                            }
                        }
                        //Query database for that login


                        break;
                    case "2":
                        System.out.println("Register an account");;
                        System.out.println("\nEnter Username: ");
                        username = scanner.nextLine().trim();
                        System.out.println("Enter Password: ");
                        password = scanner.nextLine().trim();
                        System.out.println("Enter email: ");
                        email = scanner.nextLine().trim();

                        // add account to database

                        String sqlInsert = "INSERT INTO Users (userId, username, email, passwordHASH) " +
                        "VALUES (?, ?, ?, ?);";
                        try (PreparedStatement registerstmt = conn.prepareStatement(sqlInsert)) {
                            registerstmt.setInt(1, 3); 
                            registerstmt.setString(2, username);
                            registerstmt.setString(3, email);
                            registerstmt.setString(4, password);

                            registerstmt.executeUpdate();
                        } catch(Exception e){
                            System.out.println("Account Already Exists");
                        }

                        System.out.println("Account Registered Successfully!");
                        break;
                    default:
                        System.out.println("\n\nInvalid option");
                }
            

        }

    }

    private static void showMenu(){
        System.out.println("Stock-X Interactive Terminal");
        System.out.println("1. hello");
        System.out.println("2. hi");
        System.out.println("3. Log out");
        System.out.println("q: quit");

    }

    private static void loginMenu(){
        System.out.println("\n\nWelcome to Stock-X");
        System.out.println("1. Log in");
        System.out.println("2. Register an account");
        System.out.println("q: quit");
    }
}
