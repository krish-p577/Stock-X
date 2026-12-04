package cs.toronto.edu.Analysis;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Scanner;

public class Analysis{
    private final AnalysisService service;
    private final Scanner scanner;

    public Analysis(Connection conn, Scanner scanner) {
        this.service = new AnalysisService(conn);
        this.scanner = scanner;
        
    }

    public void analysisMenu() throws SQLException{
        String symbol;
        while (true) {
            options();

            if (!scanner.hasNextLine()) {
                return;
            }

            switch (scanner.nextLine().trim()) {
                case "q":
                    System.out.println("\n\nQuitting ... ");
                    return;
                case "1":
                    System.out.println("Enter a stock symbol");
                    symbol = scanner.nextLine().trim();

                    historical(symbol);
                    break;
                case "2":
                    System.out.println("Enter a stock symbol");
                    symbol = scanner.nextLine().trim();
                    stockPrediction(symbol);
                    
                    break;
                case "3":
                    System.out.println("\nLogging out!");
                    return;
                default:
                    System.out.println("\n\nInvalid option");
            }
        }
        
    }



    private void historical(String symbol) throws SQLException{
        LocalDateTime startTime = LocalDateTime.now();
        LocalDateTime endTime;
        while(true){
            
            System.out.println("Choose an Interval");
            intervals();
            
            String option = scanner.nextLine().trim();
            switch (option) {
                case "q":
                    System.out.println("\nQuitting ... ");
                    return ;
                case "1":
                    endTime = startTime.minusWeeks(1);
                    break;
                case "2":
                    endTime = startTime.minusMonths(1);
                    break;
                case "3":
                    endTime = startTime.minusMonths(3);
                    break;
                case "4":
                    endTime = startTime.minusYears(1);
                    break;
                case "5":
                    endTime = startTime.minusYears(5);
                    break;
                case "6":
                    endTime = startTime.minusYears(10);
                    break;
                default:
                    System.out.println("\n\nInvalid option");
                    continue;         
        }
        break;
    }
        // find the previous data
        // TODO:  change to make a graph in TUI
        printHistoricInterval(startTime, endTime, symbol);
    }

    private void printHistoricInterval(LocalDateTime startTime, LocalDateTime endTime, String symbol) throws SQLException {
        var prices = service.getHistoricalPrices(symbol, endTime, startTime);
        if (prices.isEmpty()) {
            System.out.println("No historical closing prices found for " + symbol + " in the selected interval");
            return;
        }
        for (var price : prices) System.out.println(price.close());
    }
    private void stockPrediction(String symbol) throws SQLException {
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        LocalDate endDate;
        while (true) {
            System.out.println("Choose a timeframe in the future: ");
            intervals();

            if (!scanner.hasNextLine()) {
                return;
            }

            String option = scanner.nextLine().trim();
            switch (option) {
                case "q":
                    System.out.println("\nQuitting ... ");
                    return;
                case "1":
                    endDate = today.plusWeeks(1);
                    break;
                case "2":
                    endDate = today.plusMonths(1);
                    break;
                case "3":
                    endDate = today.plusMonths(3);
                    break;
                case "4":
                    endDate = today.plusYears(1);
                    break;
                case "5":
                    endDate = today.plusYears(5);
                    break;
                case "6":
                    endDate = today.plusYears(10);
                    break;
                default:
                    System.out.println("\n\nInvalid option");
                    continue;
            }
            break;
        }

        var prices = service.simulatePrices(symbol, now, endDate);
        if (prices.isEmpty()) {
            System.out.println("No historical closing prices found for " + symbol);
            return;
        }
        System.out.println("Simulated closing prices for " + symbol);
        for (var price : prices) System.out.printf("%s: %.2f%n", price.date(), price.close());
    }
    private static void options(){
        System.out.println("1. Historical Charts");
        System.out.println("2. Predict Future Prices");
        System.out.println("q. Quit Analysis Menu");

    }

    private static void intervals(){    
        System.out.println("1. Week");
        System.out.println("2. Month");
        System.out.println("3. Quarter");
        System.out.println("4. Year");
        System.out.println("5. Five Years");
        System.out.println("6. Ten Years");

    }

}
