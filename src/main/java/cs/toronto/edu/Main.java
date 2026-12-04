package cs.toronto.edu;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Scanner;

import cs.toronto.edu.Auth.Login;
import cs.toronto.edu.Analysis.Analysis;
import cs.toronto.edu.Portfolio.PortfolioMenu;
import cs.toronto.edu.Auth.CurrentUser;

import cs.toronto.edu.Friends.Friends;


import cs.toronto.edu.Stock.StockMenu;            
import cs.toronto.edu.Stocklist.StocklistMenu;    
import cs.toronto.edu.web.WebApplication;

public class Main {
    enum LaunchMode { TUI, CLI, WEB, HELP }

    private static final String USAGE = "Usage: Stock-X [--web | --tui | --cli | --help] (default: --tui)";

    static LaunchMode launchMode(String[] args) {
        if (args.length == 0) return LaunchMode.TUI;
        if (args.length != 1) throw new IllegalArgumentException("Choose one launch mode.");
        return switch (args[0]) {
            case "--tui" -> LaunchMode.TUI;
            case "--cli" -> LaunchMode.CLI;
            case "--web" -> LaunchMode.WEB;
            case "--help", "-h" -> LaunchMode.HELP;
            default -> throw new IllegalArgumentException("Unknown option: " + args[0]);
        };
    }

    public static void main(String[] args)  {
        LaunchMode mode;
        try {
            mode = launchMode(args);
        } catch (IllegalArgumentException error) {
            System.err.println(error.getMessage());
            System.err.println(USAGE);
            System.exit(2);
            return;
        }
        switch (mode) {
            case HELP -> System.out.println(USAGE);
            case TUI -> runTui();
            case CLI -> runCli();
            case WEB -> WebApplication.main(new String[0]);
        }
    }

    private static void runCli() {
        try (Scanner scanner = new Scanner(System.in)) {
            Class.forName("org.postgresql.Driver");

            try (Connection conn = DriverManager.getConnection(
                    "jdbc:postgresql://127.0.0.1:5433/mydb", "postgres", "postgres")) {
                System.out.println("Opened database successfully");
                Login login = new Login(conn, scanner);
                Analysis analysis = new Analysis(conn, scanner);


                while (login.run()) {
                    CurrentUser user = login.getCurrentUser();
                    Friends friends = new Friends(conn, scanner, login.getUserId(), login.getEmail());

                    if (!runMenu(scanner, analysis, conn, user, friends)) {
                        break;
                    }
                }
            }

            System.out.println("Disconnected from the database");
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void runTui() {
        try (Connection conn = DriverManager.getConnection(
                "jdbc:postgresql://127.0.0.1:5433/mydb?connectTimeout=10&socketTimeout=30", "postgres", "postgres")) {
            new cs.toronto.edu.tui.TuiApplication(conn).run();
        } catch (Exception e) {
            System.err.println("Unable to run Stock-X TUI: " + e.getMessage());
            System.exit(1);
        }
    }

    // Return true to go back to the login menu, or false to quit.
    private static boolean runMenu(Scanner scanner, Analysis analysis, Connection conn, CurrentUser user, Friends friends) throws java.sql.SQLException {
        while (true) {
            showMenu();

            if (!scanner.hasNextLine()) {
                return false;
            }

            switch (scanner.nextLine().trim()) {
                case "q":
                    System.out.println("\n\nQuitting ... ");
                    return false;
                case "1":
                    System.out.println("\nOpening friends menu...\n");
                    friends.friendsMenu();
                    break;
                case "2":
                    System.out.println("\n\nOpening analysis menu...\n");
                    analysis.analysisMenu();
                    break;
                case "3":
                    new PortfolioMenu(conn, scanner, user).run();
                    break;
                case "4":
                    new StocklistMenu(conn, scanner, user).run();
                    break;
                case "5":
                    new StockMenu(conn, scanner).run();
                    break;
                case "6":
                    System.out.println("\nLogging out!");
                    return true;
                default:
                    System.out.println("\n\nInvalid option");
            }
        }
    }

    private static void showMenu() {
        System.out.println("Stock-X Interactive Terminal");
        System.out.println("1. Friends");
        System.out.println("2. Run Stock Analysis");
        System.out.println("3. Manage Portfolios");
        System.out.println("4. Manage Stocklists");
        System.out.println("5. Manage Stocks");
        System.out.println("6. Log out");
        System.out.println("q: quit");
    }
}
