package cs.toronto.edu.web;

import io.javalin.Javalin;
import junit.framework.TestCase;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** Exercises the HTTP adapter and browser sessions with a small JDBC stand-in. */
public class WebApplicationTest extends TestCase {
    private final FakeDatabase database = new FakeDatabase();
    private Javalin app;
    private URI base;

    @Override protected void setUp() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            base = URI.create("http://127.0.0.1:" + socket.getLocalPort());
        }
        app = WebApplication.create(database::open).start("127.0.0.1", base.getPort());
    }

    @Override protected void tearDown() {
        app.stop();
    }

    public void testSignInPortfolioReadsDepositAndIsolation() throws Exception {
        HttpClient alice = browser();
        HttpClient bob = browser();
        assertEquals(200, send(alice, "GET", "/", null).statusCode());
        assertEquals(401, send(alice, "GET", "/api/portfolios", null).statusCode());
        assertEquals(401, send(alice, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"wrong\"}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}").statusCode());
        assertTrue(send(alice, "GET", "/api/session", null).body().contains("alice"));
        assertTrue(send(alice, "GET", "/api/portfolios", null).body().contains("Main"));
        assertEquals(200, send(alice, "GET", "/api/portfolios/1", null).statusCode());
        assertEquals(400, send(alice, "POST", "/api/portfolios/1/deposit", "{\"amount\":\"0\"}").statusCode());
        assertEquals(400, send(alice, "POST", "/api/portfolios/1/deposit", "{\"amount\":\"1.234\"}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/portfolios/1/deposit", "{\"amount\":\"12.50\"}").statusCode());
        assertTrue(send(alice, "GET", "/api/portfolios/1", null).body().contains("12.50"));
        assertEquals(200, send(bob, "POST", "/api/session", "{\"username\":\"bob\",\"password\":\"fixture\"}").statusCode());
        assertEquals("[]", send(bob, "GET", "/api/portfolios", null).body());
        assertEquals(404, send(bob, "GET", "/api/portfolios/1", null).statusCode());
        assertEquals(404, send(bob, "POST", "/api/portfolios/1/deposit", "{\"amount\":\"5.00\"}").statusCode());
        assertEquals(204, send(alice, "DELETE", "/api/session", null).statusCode());
        assertEquals(401, send(alice, "GET", "/api/portfolios", null).statusCode());
        assertEquals(new BigDecimal("12.50"), database.cash);
        assertTrue("Each DB operation should open its own connection", database.opens.get() >= 8);
        assertEquals("Every connection should close", database.opens.get(), database.closes.get());
    }

    public void testAccountCreationThenSignIn() throws Exception {
        HttpClient newUser = browser();
        assertEquals(400, send(newUser, "POST", "/api/accounts", "{\"username\":\"\",\"email\":\"new@fixture.test\",\"password\":\"fixture\"}").statusCode());
        assertEquals(400, send(newUser, "POST", "/api/accounts", "{\"username\":\"new\",\"email\":\"new@fixture.test\",\"password\":\" \"}").statusCode());
        assertEquals(201, send(newUser, "POST", "/api/accounts", "{\"username\":\" new \",\"email\":\"new@fixture.test\",\"password\":\"fixture\"}").statusCode());
        assertEquals(409, send(newUser, "POST", "/api/accounts", "{\"username\":\"new\",\"email\":\"other@fixture.test\",\"password\":\"fixture\"}").statusCode());
        assertEquals(409, send(newUser, "POST", "/api/accounts", "{\"username\":\"other\",\"email\":\"new@fixture.test\",\"password\":\"fixture\"}").statusCode());
        assertEquals(401, send(newUser, "GET", "/api/session", null).statusCode());
        assertEquals(401, send(newUser, "POST", "/api/session", "{\"username\":\"new\",\"password\":\"wrong\"}").statusCode());
        assertEquals(200, send(newUser, "POST", "/api/session", "{\"username\":\"new\",\"password\":\"fixture\"}").statusCode());
        assertTrue(send(newUser, "GET", "/api/session", null).body().contains("new"));
        assertEquals(database.opens.get(), database.closes.get());
    }

    public void testPortfolioActionsUseServiceRules() throws Exception {
        HttpClient alice = browser();
        HttpClient bob = browser();
        assertEquals(200, send(alice, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}").statusCode());
        assertEquals(400, send(alice, "POST", "/api/portfolios", "{\"name\":\"  \"}").statusCode());
        assertEquals(201, send(alice, "POST", "/api/portfolios", "{\"name\":\"Savings\"}").statusCode());
        assertTrue(send(alice, "GET", "/api/portfolios", null).body().contains("Savings"));
        assertEquals(200, send(alice, "POST", "/api/portfolios/1/deposit", "{\"amount\":\"100.00\"}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/portfolios/1/withdraw", "{\"amount\":\"10.00\"}").statusCode());
        assertEquals(400, send(alice, "POST", "/api/portfolios/1/withdraw", "{\"amount\":\"1000.00\"}").statusCode());
        assertEquals(400, send(alice, "POST", "/api/portfolios/1/transfer", "{\"toId\":1,\"amount\":\"5.00\"}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/portfolios/1/transfer", "{\"toId\":2,\"amount\":\"30.00\"}").statusCode());
        assertEquals(400, send(alice, "POST", "/api/portfolios/1/buy", "{\"symbol\":\"STXTST\",\"shares\":0}").statusCode());
        assertEquals(400, send(alice, "POST", "/api/portfolios/1/buy", "{\"symbol\":\"UNKNOWN\",\"shares\":1}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/portfolios/1/buy", "{\"symbol\":\"STXTST\",\"shares\":2}").statusCode());
        assertTrue(send(alice, "GET", "/api/portfolios/1", null).body().contains("STXTST"));
        assertEquals(400, send(alice, "POST", "/api/portfolios/1/sell", "{\"symbol\":\"STXTST\",\"shares\":3}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/portfolios/1/sell", "{\"symbol\":\"STXTST\",\"shares\":1}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/portfolios/1/sell", "{\"symbol\":\"STXTST\",\"shares\":1}").statusCode());
        assertEquals(200, send(bob, "POST", "/api/session", "{\"username\":\"bob\",\"password\":\"fixture\"}").statusCode());
        assertEquals(404, send(bob, "POST", "/api/portfolios/1/withdraw", "{\"amount\":\"1.00\"}").statusCode());
        assertEquals(404, send(bob, "POST", "/api/portfolios/1/transfer", "{\"toId\":2,\"amount\":\"1.00\"}").statusCode());
        assertEquals(404, send(bob, "POST", "/api/portfolios/1/buy", "{\"symbol\":\"STXTST\",\"shares\":1}").statusCode());
        assertEquals(new BigDecimal("60.00"), database.cash);
        assertEquals(new BigDecimal("30.00"), database.secondCash);
        assertEquals(0, database.shares);
        assertEquals(database.opens.get(), database.closes.get());
    }

    public void testStockLookupAndDailyRecording() throws Exception {
        HttpClient browser = browser();
        String daily = "{\"symbol\":\"NEW\",\"date\":\"2020-01-03\",\"open\":10,\"high\":12,\"low\":9,\"close\":11,\"volume\":500}";
        assertEquals(401, send(browser, "GET", "/api/stocks/STXTST", null).statusCode());
        assertEquals(401, send(browser, "POST", "/api/stocks/daily", daily).statusCode());
        assertEquals(200, send(browser, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}").statusCode());
        assertEquals(200, send(browser, "GET", "/api/stocks/STXTST", null).statusCode());
        assertEquals(404, send(browser, "GET", "/api/stocks/UNKNOWN", null).statusCode());
        assertEquals(400, send(browser, "POST", "/api/stocks/daily", daily.replace("2020-01-03", "bad-date")).statusCode());
        assertEquals(400, send(browser, "POST", "/api/stocks/daily", daily.replace("\"low\":9", "\"low\":13")).statusCode());
        assertEquals(200, send(browser, "POST", "/api/stocks/daily", daily).statusCode());
        String quote = send(browser, "GET", "/api/stocks/NEW", null).body();
        assertTrue(quote.contains("\"symbol\":\"NEW\""));
        assertTrue(quote.contains("\"volume\":500"));
        assertEquals(400, send(browser, "POST", "/api/stocks/daily", daily).statusCode());
        assertEquals(database.opens.get(), database.closes.get());
    }

    public void testStocklistReadsOwnerActionsAndAccess() throws Exception {
        HttpClient alice = browser();
        HttpClient bob = browser();
        assertEquals(401, send(alice, "GET", "/api/stocklists", null).statusCode());
        assertEquals(200, send(alice, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}").statusCode());
        assertEquals(400, send(alice, "POST", "/api/stocklists", "{\"name\":\" \"}").statusCode());
        assertEquals(201, send(alice, "POST", "/api/stocklists", "{\"name\":\"Watchlist\"}").statusCode());
        assertTrue(send(alice, "GET", "/api/stocklists", null).body().contains("Watchlist"));
        assertEquals(200, send(alice, "GET", "/api/stocklists/1", null).statusCode());
        assertEquals(400, send(alice, "POST", "/api/stocklists/1/stocks", "{\"symbol\":\"UNKNOWN\",\"shares\":1}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/stocklists/1/stocks", "{\"symbol\":\"STXTST\",\"shares\":2}").statusCode());
        assertTrue(send(alice, "GET", "/api/stocklists/1", null).body().contains("STXTST"));
        assertEquals(400, send(alice, "PUT", "/api/stocklists/1/visibility", "{}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/stocklists/1/share", "{\"username\":\"bob\"}").statusCode());
        assertEquals(200, send(bob, "POST", "/api/session", "{\"username\":\"bob\",\"password\":\"fixture\"}").statusCode());
        assertTrue(send(bob, "GET", "/api/stocklists", null).body().contains("Watchlist"));
        assertEquals(200, send(bob, "GET", "/api/stocklists/1", null).statusCode());
        assertEquals(403, send(bob, "POST", "/api/stocklists/1/stocks", "{\"symbol\":\"STXTST\",\"shares\":1}").statusCode());
        assertEquals(403, send(bob, "DELETE", "/api/stocklists/1", null).statusCode());
        assertEquals(200, send(alice, "PUT", "/api/stocklists/1/visibility", "{\"publicList\":true}").statusCode());
        assertTrue(send(bob, "GET", "/api/stocklists", null).body().contains("\"visibility\":\"public\""));
        assertEquals(400, send(alice, "POST", "/api/stocklists/1/share", "{\"username\":\"bob\"}").statusCode());
        assertEquals(200, send(alice, "DELETE", "/api/stocklists/1/share", "{\"username\":\"bob\"}").statusCode());
        assertEquals(200, send(alice, "PUT", "/api/stocklists/1/visibility", "{\"publicList\":false}").statusCode());
        assertEquals(404, send(bob, "GET", "/api/stocklists/1", null).statusCode());
        assertEquals(200, send(alice, "DELETE", "/api/stocklists/1/stocks/STXTST", null).statusCode());
        assertEquals(200, send(alice, "DELETE", "/api/stocklists/1", null).statusCode());
        assertEquals("[]", send(alice, "GET", "/api/stocklists", null).body());
        assertEquals(database.opens.get(), database.closes.get());
    }

    public void testReviewVisibilityEditingModerationAndRevokedAccessDeletion() throws Exception {
        HttpClient alice = browser();
        HttpClient bob = browser();
        assertEquals(401, send(alice, "GET", "/api/stocklists/1/reviews", null).statusCode());
        assertEquals(200, send(alice, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}").statusCode());
        assertEquals(201, send(alice, "POST", "/api/stocklists", "{\"name\":\"Reviewed\"}").statusCode());
        assertEquals("[]", send(alice, "GET", "/api/stocklists/1/reviews", null).body());
        assertEquals(400, send(alice, "PUT", "/api/stocklists/1/reviews/mine", "{}").statusCode());
        assertEquals(200, send(alice, "PUT", "/api/stocklists/1/reviews/mine", "{\"content\":\"First\"}").statusCode());
        assertEquals(200, send(alice, "PUT", "/api/stocklists/1/reviews/mine", "{\"content\":\"Edited\"}").statusCode());
        String own = send(alice, "GET", "/api/stocklists/1/reviews", null).body();
        assertTrue(own.contains("Edited"));
        assertTrue(own.contains("\"mine\":true"));
        assertTrue(own.contains("alice@fixture.test"));
        assertEquals(200, send(alice, "POST", "/api/stocklists/1/share", "{\"username\":\"bob\"}").statusCode());
        assertEquals(200, send(bob, "POST", "/api/session", "{\"username\":\"bob\",\"password\":\"fixture\"}").statusCode());
        assertEquals("[]", send(bob, "GET", "/api/stocklists/1/reviews", null).body());
        assertEquals(200, send(bob, "PUT", "/api/stocklists/1/reviews/mine", "{\"content\":\"Bob note\"}").statusCode());
        String privateView = send(bob, "GET", "/api/stocklists/1/reviews", null).body();
        assertTrue(privateView.contains("Bob note"));
        assertFalse(privateView.contains("Edited"));
        assertFalse(privateView.contains("bob@fixture.test"));
        assertEquals(403, send(bob, "DELETE", "/api/stocklists/1/reviews", "{\"userId\":1,\"email\":\"alice@fixture.test\"}").statusCode());
        assertEquals(404, send(alice, "DELETE", "/api/stocklists/1/reviews", "{\"userId\":2,\"email\":\"wrong@fixture.test\"}").statusCode());
        assertEquals(200, send(alice, "PUT", "/api/stocklists/1/visibility", "{\"publicList\":true}").statusCode());
        assertTrue(send(bob, "GET", "/api/stocklists/1/reviews", null).body().contains("Edited"));
        assertEquals(200, send(alice, "DELETE", "/api/stocklists/1/reviews", "{\"userId\":2,\"email\":\"bob@fixture.test\"}").statusCode());
        assertFalse(send(alice, "GET", "/api/stocklists/1/reviews", null).body().contains("Bob note"));
        assertEquals(200, send(bob, "PUT", "/api/stocklists/1/reviews/mine", "{\"content\":\"Again\"}").statusCode());
        assertEquals(200, send(alice, "PUT", "/api/stocklists/1/visibility", "{\"publicList\":false}").statusCode());
        assertEquals(200, send(alice, "DELETE", "/api/stocklists/1/share", "{\"username\":\"bob\"}").statusCode());
        assertEquals(404, send(bob, "GET", "/api/stocklists/1/reviews", null).statusCode());
        assertEquals(200, send(bob, "DELETE", "/api/stocklists/1/reviews/mine", null).statusCode());
        assertEquals(200, send(alice, "DELETE", "/api/stocklists/1/reviews/mine", null).statusCode());
        assertEquals("[]", send(alice, "GET", "/api/stocklists/1/reviews", null).body());
        assertEquals(database.opens.get(), database.closes.get());
    }

    public void testFriendRequestAcceptanceAndSessionIsolation() throws Exception {
        HttpClient alice = browser();
        HttpClient bob = browser();
        String target = "{\"username\":\"bob\",\"email\":\"bob@fixture.test\"}";
        String response = "{\"requesterId\":1,\"requesterEmail\":\"alice@fixture.test\",\"accept\":true}";
        assertEquals(401, send(alice, "GET", "/api/friends", null).statusCode());
        assertEquals(401, send(alice, "POST", "/api/friends/requests", target).statusCode());
        assertEquals(200, send(alice, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}").statusCode());
        assertEquals(200, send(bob, "POST", "/api/session", "{\"username\":\"bob\",\"password\":\"fixture\"}").statusCode());
        assertEquals("[]", send(alice, "GET", "/api/friends", null).body());
        assertEquals(400, send(alice, "POST", "/api/friends/requests", "{\"username\":\"bob\",\"email\":\"wrong@fixture.test\"}").statusCode());
        assertEquals(400, send(alice, "POST", "/api/friends/requests", "{\"username\":\"alice\",\"email\":\"alice@fixture.test\"}").statusCode());
        assertEquals(200, send(alice, "POST", "/api/friends/requests", target).statusCode());
        assertEquals(400, send(alice, "POST", "/api/friends/requests", target).statusCode());
        assertEquals("[]", send(alice, "GET", "/api/friends/requests", null).body());
        assertTrue(send(bob, "GET", "/api/friends/requests", null).body().contains("alice@fixture.test"));
        assertEquals(400, send(alice, "POST", "/api/friends/requests/respond", response).statusCode());
        assertEquals(400, send(bob, "POST", "/api/friends/requests/respond", response.replace("alice@fixture.test", "wrong@fixture.test")).statusCode());
        assertEquals(200, send(bob, "POST", "/api/friends/requests/respond", response).statusCode());
        assertEquals("[]", send(bob, "GET", "/api/friends/requests", null).body());
        assertTrue(send(alice, "GET", "/api/friends", null).body().contains("bob@fixture.test"));
        assertTrue(send(bob, "GET", "/api/friends", null).body().contains("alice@fixture.test"));
        assertEquals(400, send(bob, "POST", "/api/friends/requests/respond", response).statusCode());
        assertEquals(400, send(alice, "POST", "/api/friends/requests", target).statusCode());
        assertEquals(database.opens.get(), database.closes.get());
    }

    public void testDeclinedFriendRequestCanBeSentAgain() throws Exception {
        HttpClient alice = browser();
        HttpClient bob = browser();
        assertEquals(200, send(alice, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}").statusCode());
        assertEquals(200, send(bob, "POST", "/api/session", "{\"username\":\"bob\",\"password\":\"fixture\"}").statusCode());
        String target = "{\"username\":\"bob\",\"email\":\"bob@fixture.test\"}";
        assertEquals(200, send(alice, "POST", "/api/friends/requests", target).statusCode());
        assertEquals(200, send(bob, "POST", "/api/friends/requests/respond", "{\"requesterId\":1,\"requesterEmail\":\"alice@fixture.test\",\"accept\":false}").statusCode());
        assertEquals("[]", send(bob, "GET", "/api/friends", null).body());
        assertEquals(200, send(alice, "POST", "/api/friends/requests", target).statusCode());
        assertTrue(send(bob, "GET", "/api/friends/requests", null).body().contains("alice@fixture.test"));
        assertEquals(database.opens.get(), database.closes.get());
    }

    public void testAnalysisUsesServiceDataAndValidatesInputs() throws Exception {
        HttpClient browser = browser();
        String history = "{\"symbol\":\"stxtst\",\"interval\":\"ten-years\"}";
        String simulation = "{\"symbol\":\"STXTST\",\"interval\":\"week\"}";
        assertEquals(401, send(browser, "POST", "/api/analysis/history", history).statusCode());
        assertEquals(200, send(browser, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}").statusCode());
        assertEquals(400, send(browser, "POST", "/api/analysis/history", "{\"symbol\":\" \" ,\"interval\":\"week\"}").statusCode());
        assertEquals(400, send(browser, "POST", "/api/analysis/history", "{\"symbol\":\"STXTST\",\"interval\":\"bad\"}").statusCode());
        String prices = send(browser, "POST", "/api/analysis/history", history).body();
        assertTrue(prices.contains("\"symbol\":\"STXTST\""));
        assertTrue(prices.contains("2020-01-02T00:00"));
        assertTrue(prices.contains("\"close\":10.0"));
        assertTrue(send(browser, "POST", "/api/analysis/history", "{\"symbol\":\"UNKNOWN\",\"interval\":\"week\"}").body().contains("\"prices\":[]"));
        String predicted = send(browser, "POST", "/api/analysis/simulation", simulation).body();
        assertTrue(predicted.contains("\"symbol\":\"STXTST\""));
        assertTrue(predicted.contains("\"close\":"));
        String newDaily = "{\"symbol\":\"NEW\",\"date\":\"2020-01-03\",\"open\":10,\"high\":12,\"low\":9,\"close\":11,\"volume\":500}";
        assertEquals(200, send(browser, "POST", "/api/stocks/daily", newDaily).statusCode());
        String newHistory = send(browser, "POST", "/api/analysis/history",
                "{\"symbol\":\"NEW\",\"interval\":\"ten-years\"}").body();
        assertTrue(newHistory.contains("2020-01-03T00:00"));
        assertTrue(newHistory.contains("\"close\":11.0"));
        assertTrue(send(browser, "POST", "/api/analysis/simulation",
                "{\"symbol\":\"NEW\",\"interval\":\"week\"}").body().contains("\"close\":"));
        assertTrue(send(browser, "POST", "/api/analysis/simulation", "{\"symbol\":\"UNKNOWN\",\"interval\":\"week\"}").body().contains("\"prices\":[]"));
        assertEquals(database.opens.get(), database.closes.get());
    }

    private HttpClient browser() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    private HttpResponse<String> send(HttpClient browser, String method, String path, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(base.resolve(path));
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return browser.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static final class FakeDatabase {
        BigDecimal cash = new BigDecimal("0.00");
        BigDecimal secondCash = new BigDecimal("0.00");
        int shares;
        int nextId = 2;
        Map<Integer, String> names = new LinkedHashMap<>(Map.of(1, "Main"));
        boolean listExists;
        boolean listPublic;
        boolean sharedWithBob;
        String friendshipStatus;
        String registeredUsername;
        String registeredEmail;
        String registeredPassword;
        String listName;
        int listShares;
        Map<Integer, String> reviews = new LinkedHashMap<>();
        Map<Integer, Timestamp> reviewModified = new HashMap<>();
        Set<String> symbols = new HashSet<>(Set.of("STXTST"));
        Map<String, Map<String, Object>> quotes = new HashMap<>(Map.of("STXTST", Map.of(
                "timestamp", Timestamp.valueOf(LocalDateTime.of(2020, 1, 2, 0, 0)),
                "openAt", 10.0, "high", 12.0, "low", 9.0, "closeAt", 10.0, "volume", 100L)));
        AtomicInteger opens = new AtomicInteger();
        AtomicInteger closes = new AtomicInteger();

        Connection open() {
            opens.incrementAndGet();
            return proxy(Connection.class, (proxy, method, args) -> switch (method.getName()) {
                case "prepareStatement" -> statement((String) args[0]);
                case "close" -> { closes.incrementAndGet(); yield null; }
                case "isClosed" -> false;
                case "setAutoCommit", "commit", "rollback" -> null;
                default -> throw new UnsupportedOperationException("Connection." + method.getName());
            });
        }

        PreparedStatement statement(String sql) {
            Map<Integer, Object> params = new HashMap<>();
            return proxy(PreparedStatement.class, (proxy, method, args) -> switch (method.getName()) {
                case "setString", "setInt", "setBigDecimal", "setObject", "setDouble", "setLong", "setBoolean" -> {
                    params.put((Integer) args[0], args[1]); yield null;
                }
                case "executeQuery" -> result(sql, params);
                case "executeUpdate" -> update(sql, params);
                case "close" -> null;
                default -> throw new UnsupportedOperationException("PreparedStatement." + method.getName());
            });
        }

        int update(String sql, Map<Integer, Object> params) throws SQLException {
            if (sql.startsWith("INSERT INTO Users (username, email, passwordHash)")) {
                if (params.get(1).equals(registeredUsername) || params.get(2).equals(registeredEmail)) {
                    throw new SQLException("duplicate", "23505");
                }
                registeredUsername = (String) params.get(1);
                registeredEmail = (String) params.get(2);
                registeredPassword = (String) params.get(3);
                return 1;
            }
            if (sql.startsWith("INSERT INTO Friends")) {
                if (friendshipStatus != null && !"declined".equals(friendshipStatus)) return 0;
                friendshipStatus = "pending";
                return 1;
            }
            if (sql.startsWith("UPDATE Friends SET status")) {
                if (!"pending".equals(friendshipStatus) || !Integer.valueOf(1).equals(params.get(2))
                        || !"alice@fixture.test".equals(params.get(3)) || !Integer.valueOf(2).equals(params.get(4))
                        || !"bob@fixture.test".equals(params.get(5))) return 0;
                friendshipStatus = (String) params.get(1);
                return 1;
            }
            if (sql.startsWith("INSERT INTO ownsPortfolio")) return 1;
            if (sql.startsWith("INSERT INTO ownsStocklist")) return 1;
            if (sql.startsWith("INSERT INTO stocklistHasStock")) { listShares = (Integer) params.get(3); return 1; }
            if (sql.startsWith("UPDATE stocklistHasStock")) { listShares += (Integer) params.get(1); return 1; }
            if (sql.startsWith("DELETE FROM stocklistHasStock")) {
                int removed = listShares > 0 ? 1 : 0;
                listShares = 0;
                return removed;
            }
            if (sql.startsWith("UPDATE Stocklist SET isPublic")) { listPublic = (Boolean) params.get(1); return 1; }
            if (sql.startsWith("INSERT INTO canViewStocklist")) { sharedWithBob = true; return 1; }
            if (sql.startsWith("DELETE FROM canViewStocklist")) {
                int removed = sharedWithBob ? 1 : 0;
                sharedWithBob = false;
                return removed;
            }
            if (sql.startsWith("INSERT INTO Reviews")) {
                int userId = (Integer) params.get(1);
                reviews.put(userId, (String) params.get(4));
                reviewModified.put(userId, Timestamp.valueOf("2026-12-04 10:00:00"));
                return 1;
            }
            if (sql.startsWith("UPDATE Reviews")) {
                int userId = (Integer) params.get(3);
                reviews.put(userId, (String) params.get(1));
                reviewModified.put(userId, Timestamp.valueOf("2026-12-04 10:01:00"));
                return 1;
            }
            if (sql.startsWith("DELETE FROM Reviews")) {
                if (!params.containsKey(2)) { reviews.clear(); reviewModified.clear(); return 1; }
                int userId = (Integer) params.get(2);
                String expected = userId == 1 ? "alice@fixture.test" : "bob@fixture.test";
                if (!expected.equals(params.get(3))) return 0;
                reviewModified.remove(userId);
                return reviews.remove(userId) == null ? 0 : 1;
            }
            if (sql.startsWith("DELETE FROM ownsStocklist")) return 1;
            if (sql.startsWith("DELETE FROM Stocklist")) { listExists = false; return 1; }
            if (sql.startsWith("INSERT INTO Stock")) { symbols.add((String) params.get(1)); return 1; }
            if (sql.startsWith("INSERT INTO newStockDailyInfo")) {
                quotes.put((String) params.get(1), Map.of("timestamp", Timestamp.valueOf((LocalDateTime) params.get(2)),
                        "openAt", params.get(3), "high", params.get(4), "low", params.get(5),
                        "closeAt", params.get(6), "volume", params.get(7)));
                return 1;
            }
            if (sql.startsWith("UPDATE Portfolio SET cashAmount = cashAmount + ?")) {
                int id = (Integer) params.get(2);
                setCash(id, cashFor(id).add((BigDecimal) params.get(1)));
                return 1;
            }
            if (sql.startsWith("UPDATE Portfolio SET cashAmount = cashAmount - ?")) {
                int id = (Integer) params.get(2);
                BigDecimal amount = (BigDecimal) params.get(1);
                if (cashFor(id).compareTo(amount) < 0) return 0;
                setCash(id, cashFor(id).subtract(amount));
                return 1;
            }
            if (sql.startsWith("INSERT INTO portfolioHasStock")) { shares += (Integer) params.get(3); return 1; }
            if (sql.startsWith("DELETE FROM portfolioHasStock")) {
                if (shares != (Integer) params.get(3)) return 0;
                shares = 0;
                return 1;
            }
            if (sql.startsWith("UPDATE portfolioHasStock SET shares")) {
                int count = (Integer) params.get(1);
                if (shares <= count) return 0;
                shares -= count;
                return 1;
            }
            throw new AssertionError(sql);
        }

        BigDecimal cashFor(int id) { return id == 1 ? cash : secondCash; }
        void setCash(int id, BigDecimal value) { if (id == 1) cash = value; else secondCash = value; }

        ResultSet result(String sql, Map<Integer, Object> params) {
            List<Map<String, Object>> rows = new ArrayList<>();
            if (sql.startsWith("SELECT userId FROM users WHERE username")) {
                String username = (String) params.get(1);
                if (("alice".equals(username) || "bob".equals(username))
                        && (username + "@fixture.test").equals(params.get(2))) {
                    rows.add(Map.of("userId", "alice".equals(username) ? 1 : 2));
                }
            } else if (sql.startsWith("SELECT requesterId, requesterEmail, status FROM Friends")) {
                if (friendshipStatus != null) rows.add(Map.of("requesterId", 1,
                        "requesterEmail", "alice@fixture.test", "status", friendshipStatus));
            } else if (sql.startsWith("SELECT f.requesterId, f.requesterEmail, u.username, f.timestamp FROM Friends")) {
                if ("pending".equals(friendshipStatus) && Integer.valueOf(2).equals(params.get(1))
                        && "bob@fixture.test".equals(params.get(2))) {
                    rows.add(Map.of("requesterId", 1, "requesterEmail", "alice@fixture.test",
                            "username", "alice", "timestamp", Timestamp.valueOf("2026-12-04 10:00:00")));
                }
            } else if (sql.startsWith("SELECT u.userId, u.username, u.email FROM Friends")) {
                if ("accepted".equals(friendshipStatus)) {
                    if (Integer.valueOf(1).equals(params.get(1))) {
                        rows.add(Map.of("userId", 2, "username", "bob", "email", "bob@fixture.test"));
                    } else if (Integer.valueOf(2).equals(params.get(1))) {
                        rows.add(Map.of("userId", 1, "username", "alice", "email", "alice@fixture.test"));
                    }
                }
            } else if (sql.startsWith("SELECT userId, email, username FROM Users") && sql.contains("passwordHash")) {
                String name = (String) params.get(1);
                if ("fixture".equals(params.get(2)) && ("alice".equals(name) || "bob".equals(name))) {
                    rows.add(Map.of("userId", "alice".equals(name) ? 1 : 2, "email", name + "@fixture.test", "username", name));
                } else if (registeredUsername != null && registeredUsername.equals(name)
                        && registeredPassword.equals(params.get(2))) {
                    rows.add(Map.of("userId", 3, "email", registeredEmail, "username", registeredUsername));
                }
            } else if (sql.startsWith("SELECT userId, email, username FROM Users")) {
                if ("bob".equals(params.get(1))) rows.add(Map.of("userId", 2, "email", "bob@fixture.test", "username", "bob"));
            } else if (sql.startsWith("INSERT INTO Portfolio")) {
                int id = nextId++;
                names.put(id, (String) params.get(1));
                rows.add(Map.of("portfolioId", id));
            } else if (sql.startsWith("SELECT p.portfolioId")) {
                if (params.get(1).equals(1)) {
                    for (var portfolio : names.entrySet()) {
                        int id = portfolio.getKey();
                        rows.add(Map.of("portfolioId", id, "portfolioName", portfolio.getValue(), "cashAmount", cashFor(id)));
                    }
                }
            } else if (sql.startsWith("SELECT 1 FROM ownsPortfolio")) {
                if (params.get(1).equals(1) && names.containsKey(params.get(3))) rows.add(Map.of("exists", 1));
            } else if (sql.startsWith("SELECT portfolioName, cashAmount FROM Portfolio")) {
                int id = (Integer) params.get(1);
                rows.add(Map.of("portfolioName", names.get(id), "cashAmount", cashFor(id)));
            } else if (sql.startsWith("SELECT h.symbol")) {
                if (shares > 0) rows.add(Map.of("symbol", "STXTST", "shares", shares,
                        "lastClose", new BigDecimal("10.00"), "marketValue", new BigDecimal("10.00").multiply(BigDecimal.valueOf(shares))));
            } else if (sql.startsWith("SELECT closeAt FROM stockDailyInfo")) {
                if ("STXTST".equals(params.get(1))) rows.add(Map.of("closeAt", new BigDecimal("10.00")));
            } else if (sql.startsWith("SELECT timestamp, closeAt FROM allStockDailyInfo")) {
                Map<String, Object> quote = quotes.get(params.get(1));
                if (quote != null && !((Timestamp) quote.get("timestamp")).toLocalDateTime().isBefore((LocalDateTime) params.get(2))
                        && !((Timestamp) quote.get("timestamp")).toLocalDateTime().isAfter((LocalDateTime) params.get(3))) {
                    rows.add(Map.of("timestamp", quote.get("timestamp"), "closeAt", quote.get("closeAt")));
                }
            } else if (sql.startsWith("SELECT timestamp, openAt")) {
                Map<String, Object> quote = quotes.get(params.get(1));
                if (quote != null) rows.add(quote);
            } else if (sql.startsWith("SELECT symbol FROM allStockDailyInfo")) {
                Map<String, Object> quote = quotes.get(params.get(1));
                if (quote != null && ((Timestamp) quote.get("timestamp")).toLocalDateTime().equals(params.get(2))) {
                    rows.add(Map.of("symbol", params.get(1)));
                }
            } else if (sql.startsWith("SELECT symbol FROM Stock")) {
                if (symbols.contains(params.get(1))) rows.add(Map.of("symbol", params.get(1)));
            } else if (sql.startsWith("INSERT INTO Stocklist")) {
                listExists = true;
                listName = (String) params.get(1);
                rows.add(Map.of("stocklistId", 1));
            } else if (sql.startsWith("SELECT stocklistId FROM ownsStocklist")) {
                if (listExists && params.get(1).equals(1) && params.get(2).equals(1)) rows.add(Map.of("stocklistId", 1));
            } else if (sql.startsWith("SELECT isPublic FROM Stocklist")) {
                if (listExists) rows.add(Map.of("isPublic", listPublic));
            } else if (sql.startsWith("SELECT stocklistId FROM canViewStocklist")) {
                if (listExists && sharedWithBob && params.get(1).equals(1) && params.get(2).equals(2)) rows.add(Map.of("stocklistId", 1));
            } else if (sql.startsWith("SELECT COUNT(*) AS total FROM canViewStocklist")) {
                rows.add(Map.of("total", sharedWithBob ? 1 : 0));
            } else if (sql.startsWith("SELECT status FROM Friends")) {
                rows.add(Map.of("status", "accepted"));
            } else if (sql.startsWith("SELECT s.stocklistId, s.stocklistName, s.isPublic")) {
                if (listExists && params.get(1).equals(1)) rows.add(Map.of("stocklistId", 1, "stocklistName", listName, "isPublic", listPublic));
            } else if (sql.startsWith("SELECT s.stocklistId, s.stocklistName, u.username")) {
                boolean sharedQuery = sql.contains("JOIN canViewStocklist");
                if (listExists && params.get(1).equals(2) && (sharedQuery ? sharedWithBob && !listPublic : listPublic)) {
                    rows.add(Map.of("stocklistId", 1, "stocklistName", listName, "username", "alice"));
                }
            } else if (sql.startsWith("SELECT stocklistName FROM Stocklist")) {
                if (listExists) rows.add(Map.of("stocklistName", listName));
            } else if (sql.startsWith("SELECT symbol, shares FROM stocklistHasStock")) {
                if (listShares > 0) rows.add(Map.of("symbol", "STXTST", "shares", listShares));
            } else if (sql.startsWith("SELECT shares FROM stocklistHasStock")) {
                if (listShares > 0) rows.add(Map.of("shares", listShares));
            } else if (sql.startsWith("SELECT closeAt FROM allStockDailyInfo")
                    && sql.contains("ORDER BY timestamp DESC LIMIT 30")) {
                Map<String, Object> quote = quotes.get(params.get(1));
                if (quote != null && !((Timestamp) quote.get("timestamp")).toLocalDateTime()
                        .isAfter((LocalDateTime) params.get(2))) rows.add(Map.of("closeAt", quote.get("closeAt")));
            } else if (sql.startsWith("SELECT closeAt FROM allStockDailyInfo")) {
                if ("STXTST".equals(params.get(1))) rows.add(Map.of("closeAt", 10.0));
            } else if (sql.startsWith("SELECT content FROM Reviews")) {
                String content = reviews.get(params.get(2));
                if (content != null) rows.add(Map.of("content", content));
            } else if (sql.startsWith("SELECT r.userId, r.email, u.username, r.content")) {
                for (var entry : reviews.entrySet()) {
                    int userId = entry.getKey();
                    if (sql.contains("AND r.userId = ?") && !params.get(2).equals(userId)) continue;
                    String username = userId == 1 ? "alice" : "bob";
                    rows.add(Map.of("userId", userId, "email", username + "@fixture.test", "username", username,
                            "content", entry.getValue(), "createdAt", Timestamp.valueOf("2026-12-04 10:00:00"),
                            "modifiedAt", reviewModified.get(userId)));
                }
            } else {
                throw new AssertionError(sql);
            }
            return proxy(ResultSet.class, new InvocationHandler() {
                int index = -1;
                @Override public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                    return switch (method.getName()) {
                        case "next" -> ++index < rows.size();
                        case "getInt" -> rows.get(index).get(args[0]) instanceof Integer value ? value : 0;
                        case "getString" -> rows.get(index).get(args[0]);
                        case "getBigDecimal" -> rows.get(index).get(args[0]);
                        case "getTimestamp" -> rows.get(index).get(args[0]);
                        case "getDouble" -> ((Number) rows.get(index).get(args[0])).doubleValue();
                        case "getLong" -> ((Number) rows.get(index).get(args[0])).longValue();
                        case "getBoolean" -> rows.get(index).get(args[0]);
                        case "wasNull" -> false;
                        case "close" -> null;
                        default -> throw new UnsupportedOperationException("ResultSet." + method.getName());
                    };
                }
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
}
