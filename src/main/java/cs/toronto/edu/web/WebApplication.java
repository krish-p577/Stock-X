package cs.toronto.edu.web;

import cs.toronto.edu.Auth.AuthService;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Stock.StockService;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.staticfiles.Location;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

/** HTTP adapter. All portfolio rules and transactions remain in PortfolioService. */
public final class WebApplication {
    @FunctionalInterface
    interface Connections {
        Connection open() throws SQLException;
    }

    private record LoginInput(String username, String password) { }
    private record NameInput(String name) { }
    private record AmountInput(String amount) { }
    private record TransferInput(Integer toId, String amount) { }
    private record TradeInput(String symbol, Integer shares) { }
    private record DailyInput(String symbol, String date, Double open, Double high,
                              Double low, Double close, Long volume) { }

    private WebApplication() { }

    public static void main(String[] args) {
        String url = setting("STOCKX_DB_URL", "jdbc:postgresql://127.0.0.1:5433/mydb?connectTimeout=10&socketTimeout=30");
        String user = setting("STOCKX_DB_USER", "postgres");
        String password = setting("STOCKX_DB_PASSWORD", "postgres");
        int port = Integer.parseInt(setting("STOCKX_WEB_PORT", "7070"));
        Javalin app = create(() -> DriverManager.getConnection(url, user, password));
        app.start("127.0.0.1", port);
        System.out.println("Stock-X web UI: http://127.0.0.1:" + port);
    }

    private static String setting(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    static Javalin create(Connections connections) {
        return Javalin.create(config -> {
            config.staticFiles.add("/web", Location.CLASSPATH);

            config.routes.post("/api/session", ctx -> {
                var previous = ctx.req().getSession(false);
                if (previous != null) previous.invalidate();
                LoginInput input = ctx.bodyAsClass(LoginInput.class);
                if (input == null || input.username() == null || input.username().isBlank()
                        || input.password() == null || input.password().isBlank()) {
                    badRequest(ctx, "Enter a username and password.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    var account = new AuthService(conn).authenticate(input.username(), input.password());
                    if (account.isEmpty()) {
                        ctx.status(401).json(Map.of("message", "Invalid username or password."));
                        return;
                    }
                    ctx.sessionAttribute("user", account.get());
                    ctx.json(Map.of("username", account.get().username));
                }
            });

            config.routes.get("/api/session", ctx -> {
                CurrentUser user = requireUser(ctx);
                ctx.json(Map.of("username", user.username));
            });

            config.routes.delete("/api/session", ctx -> {
                var session = ctx.req().getSession(false);
                if (session != null) session.invalidate();
                ctx.status(204);
            });

            config.routes.get("/api/portfolios", ctx -> {
                CurrentUser user = requireUser(ctx);
                try (Connection conn = connections.open()) {
                    ctx.json(new PortfolioService(conn, user).getPortfolios());
                }
            });

            config.routes.post("/api/portfolios", ctx -> {
                CurrentUser user = requireUser(ctx);
                NameInput input = ctx.bodyAsClass(NameInput.class);
                String name = input == null || input.name() == null ? "" : input.name().trim();
                if (name.isEmpty() || name.length() > 100) {
                    badRequest(ctx, "Enter a portfolio name of up to 100 characters.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    int id = new PortfolioService(conn, user).createPortfolio(name);
                    ctx.status(201).json(Map.of("id", id, "message", "Created portfolio " + id + "."));
                }
            });

            config.routes.get("/api/portfolios/{id}", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = portfolioId(ctx);
                try (Connection conn = connections.open()) {
                    var details = new PortfolioService(conn, user).getPortfolio(id);
                    if (details.isEmpty()) {
                        ctx.status(404).json(Map.of("message", "Portfolio not found."));
                    } else {
                        ctx.json(details.get());
                    }
                }
            });

            config.routes.post("/api/portfolios/{id}/deposit", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = portfolioId(ctx);
                AmountInput input = ctx.bodyAsClass(AmountInput.class);
                BigDecimal amount = amount(input == null ? null : input.amount());
                try (Connection conn = connections.open()) {
                    var result = new PortfolioService(conn, user).depositPortfolio(id, amount);
                    portfolioResult(ctx, result);
                }
            });

            config.routes.post("/api/portfolios/{id}/withdraw", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = portfolioId(ctx);
                AmountInput input = ctx.bodyAsClass(AmountInput.class);
                BigDecimal amount = amount(input == null ? null : input.amount());
                try (Connection conn = connections.open()) {
                    portfolioResult(ctx, new PortfolioService(conn, user).withdrawPortfolio(id, amount));
                }
            });

            config.routes.post("/api/portfolios/{id}/transfer", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = portfolioId(ctx);
                TransferInput input = ctx.bodyAsClass(TransferInput.class);
                int toId = positiveId(input == null ? null : input.toId());
                BigDecimal amount = amount(input.amount());
                try (Connection conn = connections.open()) {
                    portfolioResult(ctx, new PortfolioService(conn, user).transferCash(id, toId, amount));
                }
            });

            config.routes.post("/api/portfolios/{id}/buy", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = portfolioId(ctx);
                TradeInput input = ctx.bodyAsClass(TradeInput.class);
                String symbol = symbol(input);
                int shares = shares(input);
                try (Connection conn = connections.open()) {
                    portfolioResult(ctx, new PortfolioService(conn, user).buyStock(id, symbol, shares));
                }
            });

            config.routes.post("/api/portfolios/{id}/sell", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = portfolioId(ctx);
                TradeInput input = ctx.bodyAsClass(TradeInput.class);
                String symbol = symbol(input);
                int shares = shares(input);
                try (Connection conn = connections.open()) {
                    portfolioResult(ctx, new PortfolioService(conn, user).sellStock(id, symbol, shares));
                }
            });

            config.routes.get("/api/stocks/{symbol}", ctx -> {
                requireUser(ctx);
                String symbol = symbol(ctx.pathParam("symbol"));
                try (Connection conn = connections.open()) {
                    var quote = new StockService(conn).getLatestStock(symbol);
                    if (quote.isEmpty()) {
                        ctx.status(404).json(Map.of("message", "No quote found for " + symbol + "."));
                    } else {
                        var value = quote.get();
                        ctx.json(Map.of("symbol", value.symbol(), "timestamp", value.timestamp().toString(),
                                "open", value.open(), "high", value.high(), "low", value.low(),
                                "close", value.close(), "volume", value.volume()));
                    }
                }
            });

            config.routes.post("/api/stocks/daily", ctx -> {
                requireUser(ctx);
                DailyInput input = ctx.bodyAsClass(DailyInput.class);
                String symbol = symbol(input == null ? null : input.symbol());
                LocalDate day;
                try {
                    day = LocalDate.parse(input.date());
                } catch (NullPointerException | DateTimeParseException error) {
                    badRequest(ctx, "Enter a date in YYYY-MM-DD format.");
                    return;
                }
                if (input.open() == null || input.high() == null || input.low() == null
                        || input.close() == null || input.volume() == null) {
                    badRequest(ctx, "Enter all prices and the volume.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    var result = new StockService(conn).addDailyData(symbol, day, input.open(), input.high(),
                            input.low(), input.close(), input.volume());
                    ctx.status(result.success() ? 200 : 400).json(result);
                }
            });

            config.routes.exception(SQLException.class, (error, ctx) -> {
                error.printStackTrace();
                ctx.status(500).json(Map.of("message", "Database operation failed."));
            });
        });
    }

    private static CurrentUser requireUser(Context ctx) {
        CurrentUser user = ctx.sessionAttribute("user");
        if (user == null) throw new io.javalin.http.UnauthorizedResponse("Sign in to continue.");
        return user;
    }

    private static int portfolioId(Context ctx) {
        try {
            int id = Integer.parseInt(ctx.pathParam("id"));
            if (id > 0) return id;
        } catch (NumberFormatException ignored) { }
        throw new io.javalin.http.BadRequestResponse("Invalid portfolio ID.");
    }

    private static void badRequest(Context ctx, String message) {
        ctx.status(400).json(Map.of("message", message));
    }

    private static BigDecimal amount(String value) {
        try {
            BigDecimal amount = new BigDecimal(value);
            // cashAmount is stored to cents; reject extra precision instead of silently rounding.
            if (amount.signum() > 0 && amount.scale() <= 2) return amount;
        } catch (NullPointerException | NumberFormatException ignored) { }
        throw new io.javalin.http.BadRequestResponse("Enter a positive amount with at most two decimal places.");
    }

    private static int positiveId(Integer id) {
        if (id != null && id > 0) return id;
        throw new io.javalin.http.BadRequestResponse("Choose a valid destination portfolio.");
    }

    private static String symbol(TradeInput input) {
        return symbol(input == null ? null : input.symbol());
    }

    private static String symbol(String value) {
        String symbol = value == null ? "" : value.trim();
        if (!symbol.isEmpty() && symbol.length() <= 10) return symbol;
        throw new io.javalin.http.BadRequestResponse("Enter a stock symbol of up to 10 characters.");
    }

    private static int shares(TradeInput input) {
        if (input != null && input.shares() != null && input.shares() > 0) return input.shares();
        throw new io.javalin.http.BadRequestResponse("Enter a positive whole number of shares.");
    }

    private static void portfolioResult(Context ctx, PortfolioService.OperationResult result) {
        int status = result.success() ? 200 : "Portfolio not found.".equals(result.message()) ? 404 : 400;
        ctx.status(status).json(result);
    }
}
