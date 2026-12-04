package cs.toronto.edu.Stock;

import cs.toronto.edu.Stock.StockService.StockQuote;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import junit.framework.TestCase;

public class StockServiceTest extends TestCase {
    private static final LocalDate DAY = LocalDate.of(2020, 1, 2);

    public void testLastCloseQueryKeepsParameterSeparateFromAnd() throws Exception {
        Script script = new Script(List.of(Map.of("closeAt", 12.5)));
        assertEquals(Double.valueOf(12.5), script.service().getLastClose("ABC"));
        assertTrue("SQL parameters require whitespace before AND", script.sql.get(0).contains("symbol = ? AND"));
        assertEquals(Map.of(1, "ABC", 2, "ABC"), script.bindings.get(0));
    }

    public void testLatestQuoteMapsValuesAndBindsSymbolTwice() throws Exception {
        LocalDateTime timestamp = DAY.atStartOfDay();
        Script script = new Script(List.of(Map.of("timestamp", Timestamp.valueOf(timestamp),
                "openAt", 10.0, "high", 12.0, "low", 9.0, "closeAt", 11.0, "volume", 500L)));
        StockQuote quote = script.service().getLatestStock("ABC").orElseThrow();
        assertEquals("ABC", quote.symbol());
        assertEquals(timestamp, quote.timestamp());
        assertEquals(10.0, quote.open());
        assertEquals(12.0, quote.high());
        assertEquals(9.0, quote.low());
        assertEquals(11.0, quote.close());
        assertEquals(500L, quote.volume());
        assertEquals(Map.of(1, "ABC", 2, "ABC"), script.bindings.get(0));
        assertEquals(2, script.closes);
    }

    public void testMissingQuoteReturnsEmpty() throws Exception {
        Script script = new Script(List.of());
        assertTrue(script.service().getLatestStock("NONE").isEmpty());
        assertEquals(2, script.closes);
    }

    public void testInvalidPricesVolumesAndRangesDoNotQueryDatabase() throws Exception {
        StockService service = new Script().service();
        for (double invalid : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertFalse(service.addDailyData("ABC", DAY, invalid, 12, 9, 11, 5).success());
            assertFalse(service.addDailyData("ABC", DAY, 10, invalid, 9, 11, 5).success());
            assertFalse(service.addDailyData("ABC", DAY, 10, 12, invalid, 11, 5).success());
            assertFalse(service.addDailyData("ABC", DAY, 10, 12, 9, invalid, 5).success());
        }
        assertFalse(service.addDailyData("ABC", DAY, 10, 9, 12, 11, 5).success());
        assertFalse(service.addDailyData("ABC", DAY, 10, 12, 9, 11, -1).success());
    }

    public void testDuplicateDayDoesNotBeginTransaction() throws Exception {
        Script script = new Script(List.of(Map.of("symbol", "ABC")));
        assertFalse(record(script.service()).success());
        assertTrue(script.events.isEmpty());
        assertEquals(DAY.atStartOfDay(), script.bindings.get(0).get(2));
    }

    public void testNewSymbolAndDailyDataCommitTogether() throws Exception {
        Script script = new Script(List.of(), List.of(), 1, 1);
        var result = record(script.service());
        assertTrue(result.success());
        assertTrue(result.message().contains("Added new stock ABC."));
        assertEquals(List.of("auto:false", "commit", "auto:true"), script.events);
        assertTrue(script.sql.get(2).startsWith("INSERT INTO Stock"));
        assertTrue(script.sql.get(3).startsWith("INSERT INTO newStockDailyInfo"));
        assertEquals(Map.of(1, "ABC", 2, DAY.atStartOfDay(), 3, 10.0, 4, 12.0,
                5, 9.0, 6, 11.0, 7, 500L), script.bindings.get(3));
    }

    public void testExistingSymbolOnlyInsertsDailyRow() throws Exception {
        Script script = new Script(List.of(), List.of(Map.of("symbol", "ABC")), 1);
        var result = record(script.service());
        assertTrue(result.success());
        assertFalse(result.message().contains("Added new stock"));
        assertEquals(3, script.used);
        assertEquals(List.of("auto:false", "commit", "auto:true"), script.events);
    }

    public void testDailyInsertFailureRollsBackNewSymbolAndRestoresConnection() throws Exception {
        SQLException failure = new SQLException("daily insert failed");
        Script script = new Script(List.of(), List.of(), 1, failure);
        try { record(script.service()); fail("Database error must propagate"); }
        catch (SQLException expected) { assertSame(failure, expected); }
        assertEquals(List.of("auto:false", "rollback", "auto:true"), script.events);
    }

    private StockService.OperationResult record(StockService service) throws SQLException {
        return service.addDailyData("ABC", DAY, 10, 12, 9, 11, 500);
    }

    /** JDBC boundary script: query rows, update counts, or a failure per statement. */
    private final class Script {
        final Object[] results;
        final List<String> events = new ArrayList<>();
        final List<String> sql = new ArrayList<>();
        final List<Map<Integer, Object>> bindings = new ArrayList<>();
        int used;
        int closes;

        Script(Object... results) { this.results = results; }

        StockService service() {
            Connection connection = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "setAutoCommit": events.add("auto:" + args[0]); return null;
                            case "commit", "rollback": events.add(method.getName()); return null;
                            case "prepareStatement":
                                if (used == results.length) throw new AssertionError("Unexpected SQL: " + args[0]);
                                Object result = results[used++];
                                sql.add((String) args[0]);
                                Map<Integer, Object> parameters = new HashMap<>();
                                bindings.add(parameters);
                                return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class},
                                        (stmt, action, values) -> {
                                            switch (action.getName()) {
                                                case "setString", "setObject", "setDouble", "setLong":
                                                    parameters.put((Integer) values[0], values[1]); return null;
                                                case "executeQuery":
                                                    if (result instanceof SQLException e) throw e;
                                                    @SuppressWarnings("unchecked") List<Map<String, Object>> rows = (List<Map<String, Object>>) result;
                                                    int[] position = {-1};
                                                    return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                                                            (rs, read, columns) -> {
                                                                switch (read.getName()) {
                                                                    case "next": return ++position[0] < rows.size();
                                                                    case "getTimestamp", "getDouble", "getLong": return rows.get(position[0]).get(columns[0]);
                                                                    case "close": closes++; return null;
                                                                    default: throw new AssertionError("Unexpected result action: " + read.getName());
                                                                }
                                                            });
                                                case "executeUpdate":
                                                    if (result instanceof SQLException e) throw e;
                                                    return result;
                                                case "close": closes++; return null;
                                                default: throw new AssertionError("Unexpected statement action: " + action.getName());
                                            }
                                        });
                            default: throw new AssertionError("Unexpected connection action: " + method.getName());
                        }
                    });
            return new StockService(connection);
        }
    }
}
