package cs.toronto.edu.web;

import cs.toronto.edu.Auth.AuthService;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Stock.StockService;
import cs.toronto.edu.Stocklist.StocklistService;
import cs.toronto.edu.Stocklist.ReviewService;
import cs.toronto.edu.Friends.FriendsService;
import cs.toronto.edu.Analysis.AnalysisService;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.staticfiles.Location;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.Map;

/** HTTP adapter. All portfolio rules and transactions remain in PortfolioService. */
public final class WebApplication {
    @FunctionalInterface
    interface Connections {
        Connection open() throws SQLException;
    }

    private record LoginInput(String username, String password) { }
    private record RegistrationInput(String username, String email, String password) { }
    private record NameInput(String name) { }
    private record AmountInput(String amount) { }
    private record TransferInput(Integer toId, String amount) { }
    private record TradeInput(String symbol, Integer shares) { }
    private record DailyInput(String symbol, String date, Double open, Double high,
                              Double low, Double close, Long volume) { }
    private record VisibilityInput(Boolean publicList) { }
    private record FriendInput(String username) { }
    private record ReviewInput(String content) { }
    private record ReviewTarget(Integer userId, String email) { }
    private record ReviewView(int userId, String email, String username, String content,
                              String createdAt, String modifiedAt, boolean mine) { }
    private record FriendRequestInput(String username, String email) { }
    private record FriendResponseInput(Integer requesterId, String requesterEmail, Boolean accept) { }
    private record FriendRequestView(int requesterId, String requesterEmail, String username, String sentAt) { }
    private record AnalysisInput(String symbol, String interval) { }
    private record HistoricalPriceView(String timestamp, Double close) { }
    private record SimulatedPriceView(String date, double close) { }

    private WebApplication() { }

    public static void main(String[] args) {
        // String url = setting("STOCKX_DB_URL", "jdbc:postgresql://127.0.0.1:5433/mydb?connectTimeout=10&socketTimeout=30");
        String url = "jdbc:postgresql://104.155.133.173:5432/mydb?sslmode=disable&connectTimeout=10&socketTimeout=30";
        // String user = setting("STOCKX_DB_USER", "postgres");
        String user = "postgres";
        // String password = setting("STOCKX_DB_PASSWORD", "postgres");
        String password = "postgres";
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

            config.routes.post("/api/accounts", ctx -> {
                RegistrationInput input = ctx.bodyAsClass(RegistrationInput.class);
                String username = input == null || input.username() == null ? "" : input.username().trim();
                String email = input == null || input.email() == null ? "" : input.email().trim();
                String password = input == null || input.password() == null ? "" : input.password().trim();
                if (username.isEmpty() || username.length() > 100 || email.isEmpty()
                        || email.length() > 50 || password.isEmpty()) {
                    badRequest(ctx, "Enter a username, email, and password within the field limits.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    if (new AuthService(conn).register(username, email, password)) {
                        ctx.status(201).json(Map.of("message", "Account created. You can now sign in."));
                    } else {
                        ctx.status(409).json(Map.of("message", "Account already exists."));
                    }
                }
            });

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

            config.routes.get("/api/portfolios/{id}/statistics", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = portfolioId(ctx);
                try (Connection conn = connections.open()) {
                    var statistics = new PortfolioService(conn, user).getPortfolioStatistics(id);
                    if (statistics.isEmpty()) {
                        ctx.status(404).json(Map.of("message", "Portfolio not found."));
                    } else {
                        ctx.json(statistics.get());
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

            config.routes.get("/api/stocklists", ctx -> {
                CurrentUser user = requireUser(ctx);
                try (Connection conn = connections.open()) {
                    ctx.json(new StocklistService(conn, user).getAccessibleStocklists());
                }
            });

            config.routes.post("/api/stocklists", ctx -> {
                CurrentUser user = requireUser(ctx);
                NameInput input = ctx.bodyAsClass(NameInput.class);
                String name = input == null || input.name() == null ? "" : input.name().trim();
                if (name.isEmpty() || name.length() > 100) {
                    badRequest(ctx, "Enter a stocklist name of up to 100 characters.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    int id = new StocklistService(conn, user).createStocklist(name);
                    ctx.status(201).json(Map.of("id", id, "message", "Created stocklist " + id + "."));
                }
            });

            config.routes.get("/api/stocklists/{id}", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                try (Connection conn = connections.open()) {
                    var details = new StocklistService(conn, user).getStocklist(id);
                    if (details.isEmpty()) ctx.status(404).json(Map.of("message", "Stocklist not found."));
                    else ctx.json(details.get());
                }
            });

            config.routes.delete("/api/stocklists/{id}", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                try (Connection conn = connections.open()) {
                    stocklistResult(ctx, new StocklistService(conn, user).deleteStocklist(id));
                }
            });

            config.routes.post("/api/stocklists/{id}/stocks", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                TradeInput input = ctx.bodyAsClass(TradeInput.class);
                String symbol = symbol(input);
                int shares = shares(input);
                try (Connection conn = connections.open()) {
                    stocklistResult(ctx, new StocklistService(conn, user).addStock(id, symbol, shares));
                }
            });

            config.routes.delete("/api/stocklists/{id}/stocks/{symbol}", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                String symbol = symbol(ctx.pathParam("symbol"));
                try (Connection conn = connections.open()) {
                    stocklistResult(ctx, new StocklistService(conn, user).removeStock(id, symbol));
                }
            });

            config.routes.put("/api/stocklists/{id}/visibility", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                VisibilityInput input = ctx.bodyAsClass(VisibilityInput.class);
                if (input == null || input.publicList() == null) {
                    badRequest(ctx, "Choose public or private visibility.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    stocklistResult(ctx, new StocklistService(conn, user).setPublic(id, input.publicList()));
                }
            });

            config.routes.post("/api/stocklists/{id}/share", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                FriendInput input = ctx.bodyAsClass(FriendInput.class);
                String username = friendName(input);
                try (Connection conn = connections.open()) {
                    stocklistResult(ctx, new StocklistService(conn, user).shareWithFriend(id, username));
                }
            });

            config.routes.delete("/api/stocklists/{id}/share", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                FriendInput input = ctx.bodyAsClass(FriendInput.class);
                String username = friendName(input);
                try (Connection conn = connections.open()) {
                    stocklistResult(ctx, new StocklistService(conn, user).unshare(id, username));
                }
            });

            config.routes.get("/api/stocklists/{id}/reviews", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                try (Connection conn = connections.open()) {
                    StocklistService lists = new StocklistService(conn, user);
                    if (!lists.canAccess(id)) {
                        ctx.status(404).json(Map.of("message", "Stocklist not found."));
                        return;
                    }
                    boolean owner = lists.isOwner(id);
                    var reviews = new ReviewService(conn, user).getReviews(id).stream()
                            .map(review -> new ReviewView(owner ? review.userId() : 0,
                                    owner ? review.email() : null, review.username(),
                                    review.content(), review.createdAt().toLocalDateTime().toString(),
                                    review.modifiedAt().toLocalDateTime().toString(),
                                    review.userId() == user.userId && review.email().equals(user.email)))
                            .toList();
                    ctx.json(reviews);
                }
            });

            config.routes.put("/api/stocklists/{id}/reviews/mine", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                ReviewInput input = ctx.bodyAsClass(ReviewInput.class);
                if (input == null || input.content() == null) {
                    badRequest(ctx, "Enter a review.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    reviewResult(ctx, new ReviewService(conn, user).writeReview(id, input.content()));
                }
            });

            config.routes.delete("/api/stocklists/{id}/reviews/mine", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                try (Connection conn = connections.open()) {
                    reviewResult(ctx, new ReviewService(conn, user).deleteMyReview(id));
                }
            });

            config.routes.delete("/api/stocklists/{id}/reviews", ctx -> {
                CurrentUser user = requireUser(ctx);
                int id = stocklistId(ctx);
                ReviewTarget input = ctx.bodyAsClass(ReviewTarget.class);
                if (input == null || input.userId() == null || input.userId() <= 0
                        || input.email() == null || input.email().isBlank()) {
                    badRequest(ctx, "Choose a review to remove.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    reviewResult(ctx, new ReviewService(conn, user)
                            .deleteReviewOnMyList(id, input.userId(), input.email()));
                }
            });

            config.routes.get("/api/friends", ctx -> {
                CurrentUser user = requireUser(ctx);
                try (Connection conn = connections.open()) {
                    ctx.json(new FriendsService(conn, user).getFriends());
                }
            });

            config.routes.get("/api/friends/requests", ctx -> {
                CurrentUser user = requireUser(ctx);
                try (Connection conn = connections.open()) {
                    var requests = new FriendsService(conn, user).getReceivedRequests().stream()
                            .map(request -> new FriendRequestView(request.requesterId(), request.requesterEmail(),
                                    request.username(), request.sentAt() == null ? null
                                            : request.sentAt().toLocalDateTime().toString()))
                            .toList();
                    ctx.json(requests);
                }
            });

            config.routes.post("/api/friends/requests", ctx -> {
                CurrentUser user = requireUser(ctx);
                FriendRequestInput input = ctx.bodyAsClass(FriendRequestInput.class);
                String username = input == null || input.username() == null ? "" : input.username().trim();
                String email = input == null || input.email() == null ? "" : input.email().trim();
                if (username.isEmpty() || email.isEmpty()) {
                    badRequest(ctx, "Enter a username and email.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    friendResult(ctx, new FriendsService(conn, user).sendRequest(username, email));
                }
            });

            config.routes.post("/api/friends/requests/respond", ctx -> {
                CurrentUser user = requireUser(ctx);
                FriendResponseInput input = ctx.bodyAsClass(FriendResponseInput.class);
                if (input == null || input.requesterId() == null || input.requesterId() <= 0
                        || input.requesterEmail() == null || input.requesterEmail().isBlank()
                        || input.accept() == null) {
                    badRequest(ctx, "Choose a request to answer.");
                    return;
                }
                try (Connection conn = connections.open()) {
                    friendResult(ctx, new FriendsService(conn, user).respondToRequest(
                            input.requesterId(), input.requesterEmail(), input.accept()));
                }
            });

            config.routes.post("/api/analysis/history", ctx -> {
                requireUser(ctx);
                AnalysisInput input = ctx.bodyAsClass(AnalysisInput.class);
                String symbol = analysisSymbol(input);
                Period period = analysisPeriod(input);
                LocalDateTime to = LocalDateTime.now();
                LocalDateTime from = to.minus(period);
                try (Connection conn = connections.open()) {
                    var prices = new AnalysisService(conn).getHistoricalPrices(symbol, from, to).stream()
                            .map(row -> new HistoricalPriceView(row.timestamp().toString(), row.close()))
                            .toList();
                    ctx.json(Map.of("symbol", symbol, "from", from.toString(), "to", to.toString(),
                            "prices", prices));
                }
            });

            config.routes.post("/api/analysis/simulation", ctx -> {
                requireUser(ctx);
                AnalysisInput input = ctx.bodyAsClass(AnalysisInput.class);
                String symbol = analysisSymbol(input);
                Period period = analysisPeriod(input);
                LocalDateTime now = LocalDateTime.now();
                LocalDate end = now.toLocalDate().plus(period);
                try (Connection conn = connections.open()) {
                    var prices = new AnalysisService(conn).simulatePrices(symbol, now, end).stream()
                            .map(row -> new SimulatedPriceView(row.date().toString(), row.close()))
                            .toList();
                    ctx.json(Map.of("symbol", symbol, "from", now.toLocalDate().plusDays(1).toString(),
                            "to", end.toString(), "prices", prices));
                }
            });

            config.routes.exception(SQLException.class, (error, ctx) -> {
                error.printStackTrace();
                ctx.status(500).json(Map.of("message", "Database operation failed."));
            });
        });
    }

    private static String analysisSymbol(AnalysisInput input) {
        String symbol = input == null || input.symbol() == null ? "" : input.symbol().trim().toUpperCase(java.util.Locale.ROOT);
        if (symbol.isEmpty() || symbol.length() > 10) {
            throw new io.javalin.http.BadRequestResponse("Enter a stock symbol up to 10 characters.");
        }
        return symbol;
    }

    private static Period analysisPeriod(AnalysisInput input) {
        String interval = input == null ? null : input.interval();
        if (interval == null) throw new io.javalin.http.BadRequestResponse("Choose an interval.");
        return switch (interval) {
            case "week" -> Period.ofWeeks(1);
            case "month" -> Period.ofMonths(1);
            case "quarter" -> Period.ofMonths(3);
            case "year" -> Period.ofYears(1);
            case "five-years" -> Period.ofYears(5);
            case "ten-years" -> Period.ofYears(10);
            default -> throw new io.javalin.http.BadRequestResponse("Choose a valid interval.");
        };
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

    private static int stocklistId(Context ctx) {
        try {
            int id = Integer.parseInt(ctx.pathParam("id"));
            if (id > 0) return id;
        } catch (NumberFormatException ignored) { }
        throw new io.javalin.http.BadRequestResponse("Invalid stocklist ID.");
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

    private static String friendName(FriendInput input) {
        String username = input == null || input.username() == null ? "" : input.username().trim();
        if (!username.isEmpty() && username.length() <= 100) return username;
        throw new io.javalin.http.BadRequestResponse("Enter a friend's username.");
    }

    private static void portfolioResult(Context ctx, PortfolioService.OperationResult result) {
        int status = result.success() ? 200 : "Portfolio not found.".equals(result.message()) ? 404 : 400;
        ctx.status(status).json(result);
    }

    private static void stocklistResult(Context ctx, StocklistService.OperationResult result) {
        int status = result.success() ? 200 : result.message().startsWith("You can") ? 403 : 400;
        ctx.status(status).json(result);
    }

    private static void reviewResult(Context ctx, ReviewService.OperationResult result) {
        int status = result.success() ? 200
                : result.message().equals("Stock list not found.") || result.message().equals("The selected review no longer exists.") ? 404
                : result.message().startsWith("You can only remove reviews") ? 403 : 400;
        ctx.status(status).json(result);
    }

    private static void friendResult(Context ctx, FriendsService.OperationResult result) {
        ctx.status(result.success() ? 200 : 400).json(result);
    }
}
