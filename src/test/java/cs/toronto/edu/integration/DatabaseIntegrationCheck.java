package cs.toronto.edu.integration;

import cs.toronto.edu.Auth.*;
import cs.toronto.edu.Analysis.AnalysisService;
import cs.toronto.edu.Friends.FriendsService;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Stock.StockService;
import cs.toronto.edu.Stocklist.*;
import java.lang.reflect.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.UUID;

/** Opt-in real PostgreSQL check. All fixtures and their schema are rolled back. */
public final class DatabaseIntegrationCheck {
    public static void main(String[] args) throws Exception {
        String url = System.getenv().getOrDefault("STOCKX_TEST_DB_URL",
                "jdbc:postgresql://127.0.0.1:5433/mydb?connectTimeout=5&socketTimeout=30");
        String username = System.getenv().getOrDefault("STOCKX_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("STOCKX_TEST_DB_PASSWORD", "postgres");
        String schema = "stockx_service_check_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection database = DriverManager.getConnection(url, username, password)) {
            database.setAutoCommit(false);
            try {
                try (Statement statement = database.createStatement()) {
                    statement.execute("CREATE SCHEMA " + schema);
                    statement.execute("SET LOCAL search_path TO " + schema);
                    statement.execute(Files.readString(Path.of("schema/schema.sql")));
                }
                checkServices(transactionView(database));
            } finally {
                database.rollback();
            }
            try (PreparedStatement statement = database.prepareStatement(
                    "SELECT 1 FROM pg_namespace WHERE nspname = ?")) {
                statement.setString(1, schema);
                try (ResultSet rows = statement.executeQuery()) {
                    check(!rows.next(), "Fixture schema must be removed by rollback");
                }
            }
            System.out.println("PASS: disposable schema and all fixtures rolled back");
        }
    }

    private static void checkServices(Connection conn) throws Exception {
        AuthService auth = new AuthService(conn);
        check(auth.register("alice", "alice@fixture.test", "fixture"), "Register Alice");
        check(auth.register("bob", "bob@fixture.test", "fixture"), "Register Bob");
        check(auth.register("carol", "carol@fixture.test", "fixture"), "Register Carol");
        Savepoint duplicateUsername = conn.setSavepoint();
        check(!auth.register("alice", "another@fixture.test", "fixture"), "Duplicate username rejected");
        conn.rollback(duplicateUsername);
        Savepoint duplicateEmail = conn.setSavepoint();
        check(!auth.register("another", "alice@fixture.test", "fixture"), "Duplicate email rejected");
        conn.rollback(duplicateEmail);
        CurrentUser alice = auth.authenticate("alice", "fixture").orElseThrow();
        CurrentUser bob = auth.authenticate("bob", "fixture").orElseThrow();
        CurrentUser carol = auth.authenticate("carol", "fixture").orElseThrow();
        check(auth.authenticate("alice", "wrong").isEmpty(), "Invalid login");
        FriendsService aliceFriends = new FriendsService(conn, alice);
        FriendsService bobFriends = new FriendsService(conn, bob);
        check(aliceFriends.sendRequest("bob", bob.email).success(), "Send request");
        var request = bobFriends.getReceivedRequests().get(0);
        check(bobFriends.respondToRequest(request.requesterId(), request.requesterEmail(), true).success(), "Accept request");
        check(aliceFriends.getFriends().size() == 1 && bobFriends.getFriends().size() == 1, "Bidirectional friends");
        System.out.println("PASS: authentication and friendship SQL");

        LocalDateTime now = LocalDateTime.now();
        try (Statement statement = conn.createStatement()) {
            statement.executeUpdate("INSERT INTO Stock(symbol) VALUES ('STXTST')");
        }
        try (PreparedStatement statement = conn.prepareStatement(
                "INSERT INTO stockDailyInfo(symbol,timestamp,openAt,high,low,closeAt,volume) VALUES ('STXTST',?,10,12,9,10,100)")) {
            statement.setObject(1, now.minusDays(1)); statement.executeUpdate();
        }
        StockService stocks = new StockService(conn);
        check(stocks.getLatestStock("STXTST").isPresent(), "Latest quote");
        check(stocks.getLastClose("STXTST") == 10.0, "Last close");
        check(stocks.addDailyData("STXNEW", now.toLocalDate(), 20, 22, 19, 21, 500).success(), "New daily data");
        check(stocks.getLatestStock("STXNEW").orElseThrow().volume() == 500, "Combined stock view");
        AnalysisService analysis = new AnalysisService(conn);
        check(analysis.getHistoricalPrices("STXTST", now.minusWeeks(1), now).size() == 1, "Historical query");
        check(analysis.simulatePrices("STXTST", now, now.toLocalDate().plusWeeks(1)).size() == 7, "Simulation seed");
        check(analysis.getHistoricalPrices("STXNEW", now.minusWeeks(1), now).size() == 1,
                "Newly recorded data appears in analysis history");
        check(analysis.simulatePrices("STXNEW", now, now.toLocalDate().plusWeeks(1)).size() == 7,
                "Newly recorded data seeds analysis simulation");
        System.out.println("PASS: stock and analysis SQL");

        PortfolioService portfolios = new PortfolioService(conn, alice);
        int first = portfolios.createPortfolio("Main");
        int second = portfolios.createPortfolio("Savings");
        check(portfolios.depositPortfolio(first, new BigDecimal("1000.00")).success(), "Deposit");
        check(portfolios.withdrawPortfolio(first, new BigDecimal("25.00")).success(), "Withdrawal");
        check(portfolios.transferCash(first, second, new BigDecimal("50.00")).success(), "Transfer");
        check(portfolios.buyStock(first, "STXTST", 2).success(), "Buy stock");
        check(portfolios.sellStock(first, "STXTST", 1).success(), "Partial sale");
        check(portfolios.sellStock(first, "STXTST", 1).success(), "Full sale");
        check(portfolios.getPortfolio(first).orElseThrow().holdings().isEmpty(), "Full sale removes holding");
        check(!new PortfolioService(conn, bob).depositPortfolio(first, BigDecimal.ONE).success(), "Portfolio ownership");
        check(portfolios.getPortfolios().size() == 2, "Portfolio listing");
        System.out.println("PASS: portfolio reads and transactions");

        StocklistService lists = new StocklistService(conn, alice);
        int list = lists.createStocklist("Fixture list");
        check(lists.addStock(list, "STXTST", 3).success(), "Add holding");
        check(lists.shareWithFriend(list, "bob").success(), "Share with friend");
        check(new StocklistService(conn, bob).canAccess(list), "Shared access");
        check(!new StocklistService(conn, carol).canAccess(list), "Private access denied");
        ReviewService aliceReviews = new ReviewService(conn, alice);
        ReviewService bobReviews = new ReviewService(conn, bob);
        check(aliceReviews.writeReview(list, "Owner review").success(), "Owner review");
        check(bobReviews.writeReview(list, "Shared review\nSecond line").success(), "Shared review");
        check(aliceReviews.getReviews(list).size() == 2, "Owner sees all reviews");
        check(bobReviews.getReviews(list).size() == 1, "Private viewer sees own review only");
        check(lists.setPublic(list, true).success(), "Public visibility");
        check(new ReviewService(conn, carol).getReviews(list).size() == 2, "Public viewer sees all reviews");
        check(bobReviews.writeReview(list, "Updated shared review").success(), "Edit review");
        check(aliceReviews.deleteReviewOnMyList(list, bob.userId, bob.email).success(), "Owner moderation");
        check(aliceReviews.deleteMyReview(list).success(), "Delete own review");
        check(bobReviews.writeReview(list, "Review before access revocation").success(), "Review before revocation");
        check(lists.setPublic(list, false).success(), "Non-public visibility");
        check(lists.unshare(list, "bob").success(), "Unshare");
        check(bobReviews.getReviews(list).isEmpty(), "Revoked access hides reviews");
        check(bobReviews.deleteMyReview(list).success(), "Self-deletion after access revocation");
        check(lists.removeStock(list, "STXTST").success(), "Remove holding");
        check(lists.deleteStocklist(list).success(), "Delete list transaction");
        check(lists.getAccessibleStocklists().isEmpty(), "Deleted list absent");
        System.out.println("PASS: stocklist access and review lifecycle SQL");
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }

    /** Service commits release savepoints, never the outer fixture transaction. */
    private static Connection transactionView(Connection database) {
        return (Connection) Proxy.newProxyInstance(DatabaseIntegrationCheck.class.getClassLoader(),
                new Class<?>[]{Connection.class}, new InvocationHandler() {
                    private Savepoint checkpoint;
                    private boolean autoCommit = true;
                    @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        switch (method.getName()) {
                            case "setAutoCommit":
                                boolean requested = (Boolean) args[0];
                                if (!requested && autoCommit) checkpoint = database.setSavepoint();
                                if (requested && checkpoint != null) {
                                    database.releaseSavepoint(checkpoint); checkpoint = null;
                                }
                                autoCommit = requested; return null;
                            case "getAutoCommit": return autoCommit;
                            case "commit":
                                if (checkpoint == null) throw new SQLException("No service transaction to commit");
                                database.releaseSavepoint(checkpoint); checkpoint = null; return null;
                            case "rollback":
                                if (args == null || args.length == 0) {
                                    if (checkpoint == null) throw new SQLException("No service transaction to roll back");
                                    database.rollback(checkpoint); return null;
                                }
                                break;
                            case "close": throw new SQLException("The integration check owns this connection");
                        }
                        try { return method.invoke(database, args); }
                        catch (InvocationTargetException error) { throw error.getCause(); }
                    }
                });
    }
}
