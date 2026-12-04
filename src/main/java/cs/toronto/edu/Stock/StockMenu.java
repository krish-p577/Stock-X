package cs.toronto.edu.Stock;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Scanner;

public class StockMenu {
    private final Scanner scanner;
    private final StockService service;

    public StockMenu(Connection conn, Scanner scanner) {
        this.scanner = scanner;
        this.service = new StockService(conn);
    }

    public void run() throws SQLException {
        while (true) {
            System.out.println("\nStocks");
            System.out.println("1. View latest data for a stock");
            System.out.println("2. Record new daily data for a stock");
            System.out.println("q. Back");

            if (!scanner.hasNextLine()) return;

            switch (scanner.nextLine().trim()) {
                case "1":
                    service.viewStock(readSymbol());
                    break;
                case "2":
                    String symbol = readSymbol();
                    LocalDate day = readDate("Date (YYYY-MM-DD):");
                    double open = readDouble("Open:");
                    double high = readDouble("High:");
                    double low = readDouble("Low:");
                    double close = readDouble("Close:");
                    long volume = readLong("Volume:");
                    System.out.println(service.addDailyData(symbol, day, open, high, low, close, volume).message());
                    break;
                case "q":
                    return;
                default:
                    System.out.println("Invalid option");
            }
        }
    }

    private String readSymbol() {
        System.out.println("Stock symbol (e.g. AAPL):");
        return scanner.nextLine().trim().toUpperCase();
    }

    private LocalDate readDate(String prompt) {
        while (true) {
            System.out.println(prompt);
            try {
                return LocalDate.parse(scanner.nextLine().trim());
            } catch (DateTimeParseException e) {
                System.out.println("Use the format YYYY-MM-DD, e.g. 2018-02-08.");
            }
        }
    }

    private double readDouble(String prompt) {
        while (true) {
            System.out.println(prompt);
            try {
                return Double.parseDouble(scanner.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Enter a number like 155.20.");
            }
        }
    }

    private long readLong(String prompt) {
        while (true) {
            System.out.println(prompt);
            try {
                return Long.parseLong(scanner.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Enter a whole number.");
            }
        }
    }
}
