package cs.toronto.edu.Analysis;

import java.lang.reflect.Proxy;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.DoubleSupplier;
import junit.framework.TestCase;

public class AnalysisServiceTest extends TestCase {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 4, 12, 0);

    public void testHistoryMapsDatesNullsAndInclusiveBindings() throws Exception {
        Script script = new Script(List.of(Map.of("timestamp", Timestamp.valueOf(NOW.minusDays(1)), "closeAt", 12.5),
                Map.of("timestamp", Timestamp.valueOf(NOW))));
        var result = script.service(() -> 0.5).getHistoricalPrices("ABC", NOW.minusWeeks(1), NOW);
        assertEquals(2, result.size());
        assertEquals(NOW.minusDays(1), result.get(0).timestamp());
        assertEquals(Double.valueOf(12.5), result.get(0).close());
        assertNull(result.get(1).close());
        assertEquals(Map.of(1, "ABC", 2, NOW.minusWeeks(1), 3, NOW), script.bindings);
        assertTrue(script.sql.contains("FROM allStockDailyInfo"));
        assertTrue(script.sql.contains("timestamp BETWEEN ? AND ? ORDER BY timestamp ASC"));
        assertEquals(2, script.closes);
        try { result.clear(); fail("History must be detached and immutable"); }
        catch (UnsupportedOperationException expected) { }
    }

    public void testHistoryEmptyAndReversedInterval() throws Exception {
        assertTrue(new Script(List.of()).service(() -> 0.5).getHistoricalPrices("NONE", NOW, NOW).isEmpty());
        Script script = new Script(List.of());
        try { script.service(() -> 0.5).getHistoricalPrices("ABC", NOW, NOW.minusDays(1)); fail(); }
        catch (IllegalArgumentException expected) { }
        assertNull(script.sql);
    }

    public void testSimulationPreservesAverageGrowthAndCalendarDays() throws Exception {
        Script script = new Script(List.of(Map.of("closeAt", 10.0), Map.of("closeAt", 20.0)));
        var result = script.service(() -> 0.5).simulatePrices("ABC", NOW, NOW.toLocalDate().plusDays(2));
        assertEquals(2, result.size());
        assertEquals(NOW.toLocalDate().plusDays(1), result.get(0).date());
        assertEquals(NOW.toLocalDate().plusDays(2), result.get(1).date());
        assertEquals(15.075, result.get(0).close(), 0.00000001);
        assertEquals(15.150375, result.get(1).close(), 0.00000001);
        assertEquals(Map.of(1, "ABC", 2, NOW), script.bindings);
        assertTrue(script.sql.contains("FROM allStockDailyInfo"));
        assertTrue(script.sql.contains("closeAt IS NOT NULL ORDER BY timestamp DESC LIMIT 30"));
        assertEquals(2, script.closes);
        try { result.clear(); fail("Simulation must be immutable"); }
        catch (UnsupportedOperationException expected) { }
    }

    public void testSimulationFloorAndLeapDayInclusiveEnd() throws Exception {
        LocalDateTime leapEve = LocalDateTime.of(2024, 2, 28, 12, 0);
        var result = new Script(List.of(Map.of("closeAt", 1.0))).service(() -> 0.0)
                .simulatePrices("ABC", leapEve, leapEve.toLocalDate().plusDays(2));
        assertEquals(2, result.size());
        assertEquals("2024-02-29", result.get(0).date().toString());
        assertEquals("2024-03-01", result.get(1).date().toString());
        assertEquals(0.0, result.get(0).close());
        assertEquals(0.0, result.get(1).close());
    }

    public void testSimulationWithoutSeedAndInvalidFutureDate() throws Exception {
        assertTrue(new Script(List.of()).service(() -> { throw new AssertionError("No seed means no simulation"); })
                .simulatePrices("NONE", NOW, NOW.toLocalDate().plusDays(1)).isEmpty());
        Script script = new Script(List.of());
        try { script.service(() -> 0.5).simulatePrices("ABC", NOW, NOW.toLocalDate()); fail(); }
        catch (IllegalArgumentException expected) { }
        assertNull(script.sql);
    }

    public void testDatabaseFailureClosesStatementAndPropagates() throws Exception {
        SQLException failure = new SQLException("read failed");
        Script script = new Script(List.of());
        script.failure = failure;
        try { script.service(() -> 0.5).getHistoricalPrices("ABC", NOW.minusDays(1), NOW); fail(); }
        catch (SQLException expected) { assertSame(failure, expected); }
        assertEquals(1, script.closes);
    }

    private static final class Script {
        final List<Map<String, Object>> rows;
        final Map<Integer, Object> bindings = new HashMap<>();
        String sql;
        SQLException failure;
        int closes;

        Script(List<Map<String, Object>> rows) { this.rows = rows; }

        AnalysisService service(DoubleSupplier random) {
            Connection connection = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        if (!method.getName().equals("prepareStatement")) throw new AssertionError(method.getName());
                        sql = (String) args[0];
                        return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class},
                                (statement, action, values) -> {
                                    switch (action.getName()) {
                                        case "setString", "setObject": bindings.put((Integer) values[0], values[1]); return null;
                                        case "close": closes++; return null;
                                        case "executeQuery":
                                            if (failure != null) throw failure;
                                            int[] position = {-1};
                                            boolean[] wasNull = {false};
                                            return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                                                    (result, read, columns) -> {
                                                        switch (read.getName()) {
                                                            case "next": return ++position[0] < rows.size();
                                                            case "getTimestamp": return rows.get(position[0]).get(columns[0]);
                                                            case "getDouble":
                                                                Object value = rows.get(position[0]).get(columns[0]);
                                                                wasNull[0] = value == null;
                                                                return value == null ? 0.0 : ((Number) value).doubleValue();
                                                            case "wasNull": return wasNull[0];
                                                            case "close": closes++; return null;
                                                            default: throw new AssertionError(read.getName());
                                                        }
                                                    });
                                        default: throw new AssertionError(action.getName());
                                    }
                                });
                    });
            return new AnalysisService(connection, random);
        }
    }
}
