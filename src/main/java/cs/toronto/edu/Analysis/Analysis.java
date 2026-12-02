package cs.toronto.edu.Analysis;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Scanner;

public class Analysis{
    private final Connection conn;
    private final Scanner scanner;

    public Analysis(Connection conn, Scanner scanner) {
        this.conn = conn;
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
        printHistoricInterval(conn, startTime, endTime, symbol);




    }

    private static void printHistoricInterval(Connection conn, LocalDateTime startTime, LocalDateTime endTime, String symbol) throws SQLException{
        String sql = "SELECT closeAt FROM stockDailyInfo " +
                "WHERE symbol = ? AND timestamp BETWEEN ? AND ?";

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, symbol);
            stmt.setObject(2, endTime);
            stmt.setObject(3, startTime);

            try (ResultSet datapoints = stmt.executeQuery()) {
                if (!datapoints.next()) {
                    System.out.println("No historical closing prices found for " + symbol + " in the selected interval");
                    return;
                }

                do {
                    System.out.println(datapoints.getString("closeAt"));
                } while (datapoints.next());
            }
        }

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

        String sql = "SELECT closeAt FROM stockDailyInfo " +
                "WHERE symbol = ? AND timestamp <= ? AND closeAt IS NOT NULL " +
                "ORDER BY timestamp DESC LIMIT 30";
        double totalClose = 0;
        int count = 0;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, symbol);
            stmt.setObject(2, now);

            try (ResultSet datapoints = stmt.executeQuery()) {
                while (datapoints.next()) {
                    totalClose += datapoints.getDouble("closeAt");
                    count++;
                }
            }
        }

        if (count == 0) {
            System.out.println("No historical closing prices found for " + symbol);
            return;
        }

        double predictedClose = totalClose / count;
        double dailyGrowth = predictedClose * 0.005;
        System.out.println("Simulated closing prices for " + symbol);
        for (LocalDate date = today.plusDays(1); !date.isAfter(endDate); date = date.plusDays(1)) {
            double randomChange = Math.random() * 10 - 5;
            predictedClose = Math.max(0, predictedClose + randomChange + dailyGrowth);
            System.out.printf("%s: %.2f%n", date, predictedClose);
            dailyGrowth *= 1.005;
        }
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
