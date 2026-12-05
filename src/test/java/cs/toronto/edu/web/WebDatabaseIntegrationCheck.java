package cs.toronto.edu.web;

import io.javalin.Javalin;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** Opt-in HTTP check against a disposable PostgreSQL schema. */
public final class WebDatabaseIntegrationCheck {
    private WebDatabaseIntegrationCheck() { }

    public static void main(String[] args) throws Exception {
        String url = System.getenv().getOrDefault("STOCKX_TEST_DB_URL",
                "jdbc:postgresql://127.0.0.1:5433/mydb?connectTimeout=5&socketTimeout=30");
        String username = System.getenv().getOrDefault("STOCKX_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("STOCKX_TEST_DB_PASSWORD", "postgres");
        String schema = "stockx_web_check_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection admin = DriverManager.getConnection(url, username, password)) {
            boolean created = false;
            Javalin app = null;
            try {
                try (Statement statement = admin.createStatement()) {
                    statement.execute("CREATE SCHEMA " + schema);
                    created = true;
                    statement.execute("SET search_path TO " + schema);
                    statement.execute(Files.readString(Path.of("schema/schema.sql")));
                    statement.execute("INSERT INTO Stock(symbol) VALUES ('STXTST')");
                    statement.execute("INSERT INTO stockDailyInfo(symbol,timestamp,openAt,high,low,closeAt,volume) "
                            + "VALUES ('STXTST','" + LocalDateTime.now().minusDays(1)
                            + "',10,12,9,10,100)");
                }
                int port;
                try (ServerSocket socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
                app = WebApplication.create(() -> {
                    Connection conn = DriverManager.getConnection(url, username, password);
                    try (Statement statement = conn.createStatement()) {
                        statement.execute("SET search_path TO " + schema);
                    } catch (SQLException error) {
                        conn.close();
                        throw error;
                    }
                    return conn;
                }).start("127.0.0.1", port);
                runFlows(URI.create("http://127.0.0.1:" + port));
            } finally {
                try {
                    if (app != null) app.stop();
                } finally {
                    if (created) {
                        try (Statement statement = admin.createStatement()) {
                            statement.execute("DROP SCHEMA " + schema + " CASCADE");
                        }
                    }
                }
            }
        }
        System.out.println("PASS: live HTTP flows and disposable schema cleanup");
    }

    private static void runFlows(URI base) throws Exception {
        HttpClient alice = browser();
        HttpClient bob = browser();
        check(send(alice, base, "GET", "/", null), 200, "web page");
        check(send(alice, base, "POST", "/api/accounts",
                "{\"username\":\"alice\",\"email\":\"alice@fixture.test\",\"password\":\"fixture\"}"), 201, "register Alice");
        check(send(alice, base, "POST", "/api/accounts",
                "{\"username\":\"bob\",\"email\":\"bob@fixture.test\",\"password\":\"fixture\"}"), 201, "register Bob");
        check(send(alice, base, "POST", "/api/accounts",
                "{\"username\":\"alice\",\"email\":\"other@fixture.test\",\"password\":\"fixture\"}"), 409, "duplicate account");
        check(send(alice, base, "POST", "/api/session", "{\"username\":\"alice\",\"password\":\"fixture\"}"), 200, "Alice sign in");
        check(send(bob, base, "POST", "/api/session", "{\"username\":\"bob\",\"password\":\"fixture\"}"), 200, "Bob sign in");
        check(send(alice, base, "POST", "/api/portfolios", "{\"name\":\"Main\"}"), 201, "create portfolio");
        check(send(alice, base, "POST", "/api/portfolios/1/deposit", "{\"amount\":\"100.00\"}"), 200, "deposit");
        check(send(alice, base, "POST", "/api/portfolios/1/buy", "{\"symbol\":\"STXTST\",\"shares\":2}"), 200, "buy stock");
        contains(send(alice, base, "GET", "/api/portfolios/1", null), "STXTST", "portfolio holdings");
        check(send(alice, base, "POST", "/api/stocks/daily", "{\"symbol\":\"NEW\",\"date\":\""
                + LocalDate.now().minusDays(1) + "\",\"open\":10,\"high\":12,\"low\":9,\"close\":11,\"volume\":500}"), 200, "record daily stock");
        contains(send(alice, base, "GET", "/api/stocks/NEW", null), "NEW", "latest stock");
        check(send(alice, base, "POST", "/api/friends/requests", "{\"username\":\"bob\",\"email\":\"bob@fixture.test\"}"), 200, "friend request");
        contains(send(bob, base, "GET", "/api/friends/requests", null), "alice@fixture.test", "received request");
        check(send(bob, base, "POST", "/api/friends/requests/respond", "{\"requesterId\":1,\"requesterEmail\":\"alice@fixture.test\",\"accept\":true}"), 200, "accept friend");
        contains(send(alice, base, "GET", "/api/friends", null), "bob@fixture.test", "friends list");
        check(send(alice, base, "POST", "/api/stocklists", "{\"name\":\"Watchlist\"}"), 201, "create stocklist");
        check(send(alice, base, "POST", "/api/stocklists/1/stocks", "{\"symbol\":\"STXTST\",\"shares\":2}"), 200, "add stocklist holding");
        check(send(alice, base, "POST", "/api/stocklists/1/share", "{\"username\":\"bob\"}"), 200, "share stocklist");
        contains(send(bob, base, "GET", "/api/stocklists/1", null), "STXTST", "shared stocklist");
        check(send(bob, base, "PUT", "/api/stocklists/1/reviews/mine", "{\"content\":\"Looks good\"}"), 200, "write review");
        contains(send(alice, base, "GET", "/api/stocklists/1/reviews", null), "Looks good", "owner reviews");
        contains(send(alice, base, "POST", "/api/analysis/history", "{\"symbol\":\"NEW\",\"interval\":\"week\"}"), "\"close\":11.0", "analysis history");
        contains(send(alice, base, "POST", "/api/analysis/simulation", "{\"symbol\":\"NEW\",\"interval\":\"week\"}"), "\"prices\":[", "analysis simulation");
        check(send(alice, base, "DELETE", "/api/session", null), 204, "sign out");
        check(send(alice, base, "GET", "/api/portfolios", null), 401, "signed-out access");
    }

    private static HttpClient browser() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    private static HttpResponse<String> send(HttpClient browser, URI base, String method, String path, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(base.resolve(path));
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return browser.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void check(HttpResponse<String> response, int status, String label) {
        if (response.statusCode() != status) throw new AssertionError(label + ": HTTP " + response.statusCode() + " " + response.body());
    }

    private static void contains(HttpResponse<String> response, String expected, String label) {
        check(response, 200, label);
        if (!response.body().contains(expected)) throw new AssertionError(label + ": " + response.body());
    }
}
