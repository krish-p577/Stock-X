package cs.toronto.edu.Portfolio;

import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Portfolio.PortfolioService.*;
import junit.framework.TestCase;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

public class PortfolioServiceTest extends TestCase {
    public void testInvalidAmountsAndSharesDoNotAccessDatabase() throws Exception {
        PortfolioService service = service(List.of(), new ArrayList<>());
        assertFalse(service.depositPortfolio(8, BigDecimal.ZERO).success());
        assertFalse(service.withdrawPortfolio(8, BigDecimal.ONE.negate()).success());
        assertFalse(service.buyStock(8, "ABC", 0).success());
        assertFalse(service.sellStock(8, "ABC", -1).success());
        assertFalse(service.transferCash(8, 8, BigDecimal.ONE).success());
    }

    public void testDepositAndWithdrawalReturnOutcomes() throws Exception {
        Script deposit = new Script(List.of(Map.of()), 1);
        assertTrue(deposit.service().depositPortfolio(8, new BigDecimal("20.00")).success());
        assertEquals(new BigDecimal("20.00"), deposit.bindings.get(1).get(1));
        Script removed = new Script(List.of(Map.of()), 0);
        assertFalse(removed.service().depositPortfolio(8, BigDecimal.ONE).success());
        Script withdraw = new Script(List.of(Map.of()), 0);
        assertEquals("Insufficient funds.", withdraw.service().withdrawPortfolio(8, BigDecimal.ONE).message());
    }

    public void testBuyRoundsCostAndCommitsOrRollsBack() throws Exception {
        Script success = new Script(List.of(Map.of()), List.of(Map.of("closeAt", new BigDecimal("1.005"))), 1, 1);
        assertTrue(success.service().buyStock(8, "ABC", 3).success());
        assertEquals(new BigDecimal("3.02"), success.bindings.get(2).get(1));
        assertEquals(List.of("auto:false", "commit", "auto:true"), success.events);
        Script insufficient = new Script(List.of(Map.of()), List.of(Map.of("closeAt", BigDecimal.TEN)), 0);
        assertFalse(insufficient.service().buyStock(8, "ABC", 3).success());
        assertEquals(List.of("auto:false", "rollback", "auto:true"), insufficient.events);
        assertEquals(3, insufficient.used);
    }

    public void testSellInsufficientSharesRollsBackWithoutCreditingCash() throws Exception {
        Script script = new Script(List.of(Map.of()), List.of(Map.of("closeAt", BigDecimal.TEN)), 0, 0);
        assertFalse(script.service().sellStock(8, "ABC", 3).success());
        assertEquals(List.of("auto:false", "rollback", "auto:true"), script.events);
        assertEquals(4, script.used);
    }

    public void testPartialSaleLeavesPositiveHoldingAndCreditsRoundedProceeds() throws Exception {
        Script script = new Script(List.of(Map.of()), List.of(Map.of("closeAt", new BigDecimal("1.005"))), 0, 1, 1);
        assertTrue(script.service().sellStock(8, "ABC", 3).success());
        assertEquals(new BigDecimal("3.02"), script.bindings.get(4).get(1));
        assertEquals(Map.of(1, 8, 2, "ABC", 3, 3), script.bindings.get(2));
        assertEquals(Map.of(1, 3, 2, 8, 3, "ABC", 4, 3), script.bindings.get(3));
        assertTrue(script.sql.get(3).contains("shares > ?"));
        assertEquals(List.of("auto:false", "commit", "auto:true"), script.events);
    }

    public void testFullSaleDeletesHoldingBeforeCreditingCashWithoutZeroShareUpdate() throws Exception {
        Script script = new Script(List.of(Map.of()), List.of(Map.of("closeAt", new BigDecimal("1.005"))), 1, 1);
        assertTrue(script.service().sellStock(8, "ABC", 3).success());
        assertEquals(Map.of(1, 8, 2, "ABC", 3, 3), script.bindings.get(2));
        assertTrue(script.sql.get(2).startsWith("DELETE FROM portfolioHasStock"));
        assertEquals(new BigDecimal("3.02"), script.bindings.get(3).get(1));
        assertEquals(4, script.used);
        assertEquals(List.of("auto:false", "commit", "auto:true"), script.events);
    }

    public void testSaleDatabaseFailureRollsBackHoldingChangeAndRestoresConnection() throws Exception {
        SQLException failure = new SQLException("cash credit failed");
        Script full = new Script(List.of(Map.of()), List.of(Map.of("closeAt", BigDecimal.TEN)), 1, failure);
        try { full.service().sellStock(8, "ABC", 3); fail("Credit failure must propagate"); }
        catch (SQLException expected) { assertSame(failure, expected); }
        assertEquals(List.of("auto:false", "rollback", "auto:true"), full.events);
        Script partial = new Script(List.of(Map.of()), List.of(Map.of("closeAt", BigDecimal.TEN)), 0, failure);
        try { partial.service().sellStock(8, "ABC", 3); fail("Holding update failure must propagate"); }
        catch (SQLException expected) { assertSame(failure, expected); }
        assertEquals(List.of("auto:false", "rollback", "auto:true"), partial.events);
    }

    public void testTransferRollsBackOnInsufficientFundsOrDatabaseFailure() throws Exception {
        Script insufficient = new Script(List.of(Map.of()), List.of(Map.of()), 0);
        assertFalse(insufficient.service().transferCash(8, 9, BigDecimal.TEN).success());
        assertEquals(List.of("auto:false", "rollback", "auto:true"), insufficient.events);
        SQLException failure = new SQLException("write failed");
        Script broken = new Script(List.of(Map.of()), List.of(Map.of()), 1, failure);
        try {
            broken.service().transferCash(8, 9, BigDecimal.TEN);
            fail("Database failure must propagate");
        } catch (SQLException expected) { assertSame(failure, expected); }
        assertEquals(List.of("auto:false", "rollback", "auto:true"), broken.events);
    }

    public void testCreatePortfolioCommitsAndRollsBackOwnershipFailure() throws Exception {
        Script created = new Script(List.of(Map.of("portfolioId", 12)), 1);
        assertEquals(12, created.service().createPortfolio("Savings"));
        assertEquals("Savings", created.bindings.get(0).get(1));
        assertEquals(12, created.bindings.get(1).get(1));
        assertEquals(42, created.bindings.get(1).get(2));
        assertEquals("owner@example.com", created.bindings.get(1).get(3));
        assertEquals(List.of("auto:false", "commit", "auto:true"), created.events);
        SQLException failure = new SQLException("ownership insert failed");
        Script broken = new Script(List.of(Map.of("portfolioId", 12)), failure);
        try {
            broken.service().createPortfolio("Savings");
            fail("Ownership failure must propagate");
        } catch (SQLException expected) { assertSame(failure, expected); }
        assertEquals(List.of("auto:false", "rollback", "auto:true"), broken.events);
    }

    /** Scripted JDBC boundary: rows, update counts, or a failure per statement. */
    private final class Script {
        private final Object[] results;
        private final List<String> events = new ArrayList<>();
        private final List<Map<Integer, Object>> bindings = new ArrayList<>();
        private final List<String> sql = new ArrayList<>();
        private int used;

        Script(Object... results) { this.results = results; }

        PortfolioService service() {
            Connection connection = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "setAutoCommit": events.add("auto:" + args[0]); return null;
                            case "commit", "rollback": events.add(method.getName()); return null;
                            case "prepareStatement":
                                if (used == results.length) throw new AssertionError("Unexpected SQL: " + args[0]);
                                sql.add((String) args[0]);
                                Object result = results[used++];
                                Map<Integer, Object> parameters = new HashMap<>();
                                bindings.add(parameters);
                                return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class},
                                        (stmt, action, values) -> {
                                            switch (action.getName()) {
                                                case "setInt", "setString", "setBigDecimal":
                                                    parameters.put((Integer) values[0], values[1]); return null;
                                                case "executeQuery":
                                                    if (result instanceof SQLException e) throw e;
                                                    @SuppressWarnings("unchecked") List<Map<String, Object>> rows = (List<Map<String, Object>>) result;
                                                    return resultSet(rows);
                                                case "executeUpdate":
                                                    if (result instanceof SQLException e) throw e;
                                                    return result;
                                                case "close": return null;
                                                default: throw new AssertionError("Unexpected statement action: " + action.getName());
                                            }
                                        });
                            default: throw new AssertionError("Unexpected connection action: " + method.getName());
                        }
                    });
            return new PortfolioService(connection, new CurrentUser(42, "owner@example.com", "owner"));
        }
    }

    public void testUnownedPortfolioDoesNotReadDetails() throws Exception {
        List<Map<Integer, Object>> parameters = new ArrayList<>();
        PortfolioService service = service(List.of(List.of()), parameters);
        assertTrue(service.getPortfolio(8).isEmpty());
        assertEquals(1, parameters.size());
        assertEquals(42, parameters.get(0).get(1));
        assertEquals("owner@example.com", parameters.get(0).get(2));
        assertEquals(8, parameters.get(0).get(3));
    }

    public void testDetailsPreserveMissingPricesAndRoundEachHolding() throws Exception {
        List<List<Map<String, Object>>> rows = List.of(
                List.of(Map.of()),
                List.of(Map.of("portfolioName", "Savings", "cashAmount", new BigDecimal("12.00"))),
                List.of(Map.of("symbol", "ABC", "shares", 3, "lastClose", new BigDecimal("1.005"),
                        "marketValue", new BigDecimal("3.015")), Map.of("symbol", "NONE", "shares", 2)));
        PortfolioDetails details = service(rows, new ArrayList<>()).getPortfolio(8).orElseThrow();
        assertEquals("Savings", details.portfolio().name());
        assertEquals(new BigDecimal("3.02"), details.stockTotal());
        assertEquals(new BigDecimal("1.005"), details.holdings().get(0).lastClose());
        assertNull(details.holdings().get(1).lastClose());
        assertNull(details.holdings().get(1).marketValue());
        try {
            details.holdings().clear();
            fail("Results must be detached immutable lists");
        } catch (UnsupportedOperationException expected) { }
    }

    public void testListUsesSignedInIdentityAndReturnsDetachedRows() throws Exception {
        List<Map<Integer, Object>> parameters = new ArrayList<>();
        List<PortfolioSummary> result = service(List.of(List.of(Map.of("portfolioId", 8,
                "portfolioName", "Savings", "cashAmount", new BigDecimal("12.00")))), parameters).getPortfolios();
        assertEquals(1, result.size());
        assertEquals(8, result.get(0).id());
        assertEquals(new BigDecimal("12.00"), result.get(0).cash());
        assertEquals(42, parameters.get(0).get(1));
        assertEquals("owner@example.com", parameters.get(0).get(2));
    }

    private PortfolioService service(List<List<Map<String, Object>>> results,
                                     List<Map<Integer, Object>> parameters) {
        int[] query = {0};
        Connection connection = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if (method.getName().equals("prepareStatement")) {
                        if (query[0] >= results.size()) throw new AssertionError("Unexpected database query");
                        List<Map<String, Object>> rows = results.get(query[0]++);
                        Map<Integer, Object> bindings = new HashMap<>();
                        parameters.add(bindings);
                        return statement(rows, bindings);
                    }
                    if (method.getName().equals("close")) return null;
                    throw new AssertionError("Unexpected Connection method: " + method.getName());
                });
        return new PortfolioService(connection, new CurrentUser(42, "owner@example.com", "owner"));
    }

    private PreparedStatement statement(List<Map<String, Object>> rows, Map<Integer, Object> bindings) {
        return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PreparedStatement.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "setInt", "setString": bindings.put((Integer) args[0], args[1]); return null;
                        case "executeQuery": return resultSet(rows);
                        case "close": return null;
                        default: throw new AssertionError("Unexpected statement method: " + method.getName());
                    }
                });
    }

    private ResultSet resultSet(List<Map<String, Object>> rows) {
        int[] position = {-1};
        return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "next": return ++position[0] < rows.size();
                        case "getInt", "getString", "getBigDecimal": return rows.get(position[0]).get(args[0]);
                        case "close": return null;
                        default: throw new AssertionError("Unexpected result method: " + method.getName());
                    }
                });
    }
}
