package cs.toronto.edu.Analysis;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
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
                    historical();
                    break;
                case "2":
                    stockPrediction();
                    
                    break;
                case "3":
                    System.out.println("\nLogging out!");
                    return;
                default:
                    System.out.println("\n\nInvalid option");
            }
        }
        
    }

    private void stockPrediction() throws SQLException{
    }

    private void historical() throws SQLException{
        LocalDateTime startTime = LocalDateTime.now();
        LocalDateTime endTime;
        while(true){
            System.out.println("Enter a stock symbol");
            String symbol = scanner.nextLine().trim();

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
                default:
                    System.out.println("\n\nInvalid option");
                    continue;         
        }
        break;
    }

        // find the previous data
        String sql = "SELECT closeAt FROM stockDailyInfo " + 
        "WHERE timestamp BETWEEN ? AND ?";

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setObject(1, endTime);
            stmt.setObject(2, startTime);

            try (ResultSet datapoints = stmt.executeQuery()) {
                while (datapoints.next()){
                    System.out.println(datapoints.getString("closeAt"));

                }
            }
        }




    }

    private static void getInterval(){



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

    }

}
