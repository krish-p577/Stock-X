package cs.toronto.edu.Stocklist;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Scanner;

import cs.toronto.edu.Auth.CurrentUser;

public class StocklistMenu {
    private final Scanner scanner;
    private final StocklistService service;

    private final ReviewService reviews;

    public StocklistMenu(Connection conn, Scanner scanner, CurrentUser user) {
        this.scanner = scanner;
        this.service = new StocklistService(conn, user);
        this.reviews = new ReviewService(conn, user);
    }

    public void run() throws SQLException {
        while (true) {
            System.out.println("\nStock Lists");
            System.out.println("1. Show stock lists I can see");
            System.out.println("2. Create stock list");
            System.out.println("3. View a stock list");
            System.out.println("4. Add stock to a list");
            System.out.println("5. Remove stock from a list");
            System.out.println("6. Make a list public");
            System.out.println("7. Make a list not public");
            System.out.println("8. Share a list with a friend");
            System.out.println("9. Stop sharing a list with a friend");
            System.out.println("10. Delete a stock list");
            System.out.println("11. Write or edit my review of a list");
            System.out.println("12. Read reviews of a list");
            System.out.println("13. Delete my review");
            System.out.println("14. Delete a review on my list");
            System.out.println("q. Back");

            if (!scanner.hasNextLine()) return;

            switch (scanner.nextLine().trim()) {
                case "1":
                    service.listAccessible();
                    break;
                case "2":
                    String name = readText("List name:");
                    if (name.isEmpty()) {
                        System.out.println("Name cannot be empty.");
                        break;
                    }
                    int id = service.createStocklist(name);
                    System.out.println("Created stock list " + id + ".");
                    break;
                case "3":
                    service.viewStocklist(readInt("List id:"));
                    break;
                case "4":
                    System.out.println(service.addStock(readInt("List id:"), readSymbol(), readInt("Number of shares:")).message());
                    break;
                case "5":
                    System.out.println(service.removeStock(readInt("List id:"), readSymbol()).message());
                    break;
                case "6":
                    System.out.println(service.setPublic(readInt("List id:"), true).message());
                    break;
                case "7":
                    System.out.println(service.setPublic(readInt("List id:"), false).message());
                    break;
                case "8":
                    System.out.println(service.shareWithFriend(readInt("List id:"), readText("Friend's username:")).message());
                    break;
                case "9":
                    System.out.println(service.unshare(readInt("List id:"), readText("Friend's username:")).message());
                    break;
                case "10":
                    System.out.println(service.deleteStocklist(readInt("List id:")).message());
                    break;
                                case "11":
                    System.out.println(reviews.writeReview(readInt("List id:"), readText("Your review (one line, max 4000 characters):")).message());
                    break;
                case "12":
                    reviews.viewReviews(readInt("List id:"));
                    break;
                case "13":
                    System.out.println(reviews.deleteMyReview(readInt("List id:")).message());
                    break;
                case "14":
                    System.out.println(reviews.deleteReviewOnMyList(readInt("List id:"), readText("Reviewer's username:")).message());
                    break;
                case "q":
                    return;
                default:
                    System.out.println("Invalid option");
            }
        }
    }

    private String readText(String prompt) {
        System.out.println(prompt);
        return scanner.nextLine().trim();
    }

    private String readSymbol() {
        return readText("Stock symbol (e.g. AAPL):").toUpperCase();
    }

    private int readInt(String prompt) {
        while (true) {
            System.out.println(prompt);
            try {
                return Integer.parseInt(scanner.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Enter a whole number.");
            }
        }
    }
}