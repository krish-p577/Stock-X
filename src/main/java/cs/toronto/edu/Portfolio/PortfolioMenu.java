package cs.toronto.edu.Portfolio;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Scanner;
import cs.toronto.edu.Auth.CurrentUser;

public class PortfolioMenu {
    private final Scanner scanner;
    private final PortfolioService service;

    public PortfolioMenu(Connection conn, Scanner scanner, CurrentUser user) {
        this.scanner = scanner;
        this.service = new PortfolioService(conn, user);
    }

        public void run() throws SQLException {
        while (true) {
            System.out.println("\nPortfolios");
            System.out.println("1. List my portfolios");
            System.out.println("2. Create portfolio");
            System.out.println("3. Deposit");
            System.out.println("4. Withdraw");
            System.out.println("5. Buy stock");
            System.out.println("6. Sell stock");
            System.out.println("7. View portfolio");
            System.out.println("8. Transfer cash between portfolios");
            System.out.println("q. Back");

            if (!scanner.hasNextLine()) return;

            switch (scanner.nextLine().trim()) {
                case "1": service.listPortfolios(); break;
                case "2":
                    System.out.println("Portfolio name:");
                    int id = service.createPortfolio(scanner.nextLine().trim());
                    System.out.println("Created portfolio " + id);
                    break;
                case "3": System.out.println(service.depositPortfolio(readInt("Portfolio id:"), readMoney("Amount:")).message()); break;
                case "4": System.out.println(service.withdrawPortfolio(readInt("Portfolio id:"), readMoney("Amount:")).message()); break;
                case "5": System.out.println(service.buyStock(readInt("Portfolio id:"), readSymbol(), readInt("Number of shares:")).message()); break;
                case "6": System.out.println(service.sellStock(readInt("Portfolio id:"), readSymbol(), readInt("Number of shares:")).message()); break;
                case "7": service.viewPortfolio(readInt("Portfolio id:")); break;
                case "8": System.out.println(service.transferCash(readInt("From portfolio id:"), readInt("To portfolio id:"), readMoney("Amount:")).message()); break;
                case "q": return;
                default: System.out.println("Invalid option");
            }
        }
    }

    private int readInt(String prompt) {
        while (true) {
            System.out.println(prompt);
            try { return Integer.parseInt(scanner.nextLine().trim()); }
            catch (NumberFormatException e) { System.out.println("Enter a whole number."); }
        }
    }

    private BigDecimal readMoney(String prompt) {
        while (true) {
            System.out.println(prompt);
            try { return new BigDecimal(scanner.nextLine().trim()); }
            catch (NumberFormatException e) { System.out.println("Enter a number like 100 or 25.50."); }
        }
    }

    private String readSymbol() {
        System.out.println("Stock symbol:");
        return scanner.nextLine().trim();
    }
}