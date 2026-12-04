package cs.toronto.edu.Stocklist;

import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Stocklist.StocklistService.*;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.*;
import junit.framework.TestCase;

public class StocklistServiceTest extends TestCase {
    private static final Map<String, Object> ROW = Map.of("stocklistId", 7);
    private static final Map<String, Object> FRIEND = Map.of("userId", 2, "email", "friend@example.com", "username", "friend");

    public void testAccessIncludesOwnerPublicAndSharedButNotPrivateOthers() throws Exception {
        Script owner = new Script(List.of(ROW));
        assertTrue(owner.service().canAccess(7));
        assertEquals(1, owner.sql.size());
        assertEquals(Map.of(1, 7, 2, 1, 3, "me@example.com"), owner.bindings.get(0));
        assertTrue(new Script(List.of(), List.of(Map.of("isPublic", true))).service().canAccess(7));
        assertTrue(new Script(List.of(), List.of(Map.of("isPublic", false)), List.of(ROW)).service().canAccess(7));
        assertFalse(new Script(List.of(), List.of(Map.of("isPublic", false)), List.of()).service().canAccess(7));
    }

    public void testMutationsRejectNonOwnerBeforeWriting() throws Exception {
        assertFalse(new Script(List.of()).service().deleteStocklist(7).success());
        assertFalse(new Script(List.of()).service().addStock(7, "ABC", 1).success());
        assertFalse(new Script(List.of()).service().removeStock(7, "ABC").success());
        assertFalse(new Script(List.of()).service().setPublic(7, true).success());
        assertFalse(new Script(List.of()).service().shareWithFriend(7, "friend").success());
        assertFalse(new Script(List.of()).service().unshare(7, "friend").success());
        assertFalse(new Script().service().addStock(7, "ABC", 0).success());
    }

    public void testSharingRequiresFriendshipAndRejectsDuplicate() throws Exception {
        Script notFriend = new Script(List.of(ROW), List.of(FRIEND), List.of());
        assertEquals("You can only share with friends.", notFriend.service().shareWithFriend(7, "friend").message());
        Script duplicate = new Script(List.of(ROW), List.of(FRIEND), List.of(Map.of("status", "accepted")), List.of(ROW));
        assertFalse(duplicate.service().shareWithFriend(7, "friend").success());
        assertEquals(4, duplicate.sql.size());
        Script share = new Script(List.of(ROW), List.of(FRIEND), List.of(Map.of("status", "accepted")), List.of(), 1);
        assertTrue(share.service().shareWithFriend(7, "friend").success());
        assertEquals(Map.of(1, 2, 2, "friend@example.com", 3, 7), share.bindings.get(4));
    }

    public void testMissingFriendAndSelfCannotBeShared() throws Exception {
        assertFalse(new Script(List.of(ROW), List.of()).service().shareWithFriend(7, "none").success());
        assertFalse(new Script(List.of(ROW), List.of(Map.of("userId", 1, "email", "me@example.com", "username", "me")))
                .service().shareWithFriend(7, "me").success());
    }

    public void testCreateCommitsOwnershipAndRollsBackFailure() throws Exception {
        Script success = new Script(List.of(ROW), 1);
        assertEquals(7, success.service().createStocklist("Watch"));
        assertEquals(List.of("auto:false", "commit", "auto:true"), success.events);
        assertEquals(Map.of(1, 7, 2, 1, 3, "me@example.com"), success.bindings.get(1));
        Script failed = new Script(List.of(ROW), new SQLException("ownership failed"));
        try { failed.service().createStocklist("Watch"); fail(); } catch (SQLException expected) { }
        assertEquals(List.of("auto:false", "rollback", "auto:true"), failed.events);
    }

    public void testDeleteCommitsAllDependentDeletesOrRollsBack() throws Exception {
        Script success = new Script(List.of(ROW), 1, 1, 1, 1, 1);
        assertTrue(success.service().deleteStocklist(7).success());
        assertEquals(List.of("auto:false", "commit", "auto:true"), success.events);
        assertTrue(success.sql.get(1).startsWith("DELETE FROM Reviews"));
        assertTrue(success.sql.get(5).startsWith("DELETE FROM Stocklist"));
        Script failed = new Script(List.of(ROW), 1, new SQLException("delete failed"));
        try { failed.service().deleteStocklist(7); fail(); } catch (SQLException expected) { }
        assertEquals(List.of("auto:false", "rollback", "auto:true"), failed.events);
    }

    public void testAccessibleRowsPreserveVisibilityAndOwnership() throws Exception {
        Script script = new Script(List.of(
                Map.of("stocklistId", 7, "stocklistName", "Private", "isPublic", false),
                Map.of("stocklistId", 8, "stocklistName", "Shared", "isPublic", false),
                Map.of("stocklistId", 9, "stocklistName", "Public", "isPublic", true)),
                List.of(Map.of("total", 0)), List.of(Map.of("total", 2)),
                List.of(Map.of("stocklistId", 10, "stocklistName", "Their shared", "username", "friend")),
                List.of(Map.of("stocklistId", 11, "stocklistName", "Their public", "username", "other")));
        List<StocklistSummary> result = script.service().getAccessibleStocklists();
        assertEquals(List.of("private", "shared", "public", "shared", "public"), result.stream().map(StocklistSummary::visibility).toList());
        assertEquals(List.of(true, true, true, false, false), result.stream().map(StocklistSummary::owned).toList());
        assertEquals("friend", result.get(3).owner());
        assertEquals(Map.of(1, 1, 2, "me@example.com"), script.bindings.get(0));
        try { result.clear(); fail(); } catch (UnsupportedOperationException expected) { }
    }

    public void testDetailsRetainMissingPricesAndTotal() throws Exception {
        Script script = new Script(List.of(ROW), List.of(Map.of("stocklistName", "Watch")),
                List.of(Map.of("symbol", "ABC", "shares", 3), Map.of("symbol", "NONE", "shares", 2)),
                List.of(Map.of("closeAt", 2.5)), List.of());
        StocklistDetails details = script.service().getStocklist(7).orElseThrow();
        assertEquals("Watch", details.name());
        assertEquals(7.5, details.total());
        assertEquals(Double.valueOf(7.5), details.holdings().get(0).marketValue());
        assertNull(details.holdings().get(1).lastClose());
        assertNull(details.holdings().get(1).marketValue());
        try { details.holdings().clear(); fail(); } catch (UnsupportedOperationException expected) { }
        assertTrue(new Script(List.of(), List.of(), List.of()).service().getStocklist(99).isEmpty());
    }

    public void testAddRemoveVisibilityAndUnshareReturnOutcomes() throws Exception {
        Script insert = new Script(List.of(ROW), List.of(Map.of("symbol", "ABC")), List.of(), 1);
        assertTrue(insert.service().addStock(7, "ABC", 2).success());
        assertEquals(Map.of(1, 7, 2, "ABC", 3, 2), insert.bindings.get(3));
        Script update = new Script(List.of(ROW), List.of(Map.of("symbol", "ABC")), List.of(Map.of("shares", 1)), 1);
        assertTrue(update.service().addStock(7, "ABC", 2).success());
        assertTrue(update.sql.get(3).startsWith("UPDATE stocklistHasStock"));
        assertFalse(new Script(List.of(ROW), List.of()).service().addStock(7, "NONE", 2).success());
        assertFalse(new Script(List.of(ROW), 0).service().removeStock(7, "NONE").success());
        assertTrue(new Script(List.of(ROW), 1).service().removeStock(7, "ABC").success());
        assertTrue(new Script(List.of(ROW), 1).service().setPublic(7, true).success());
        assertFalse(new Script(List.of(ROW), List.of(FRIEND), 0).service().unshare(7, "friend").success());
        assertTrue(new Script(List.of(ROW), List.of(FRIEND), 1).service().unshare(7, "friend").success());
    }

    private static final class Script {
        final Deque<Object> steps = new ArrayDeque<>();
        final List<String> sql = new ArrayList<>();
        final List<Map<Integer, Object>> bindings = new ArrayList<>();
        final List<String> events = new ArrayList<>();
        Script(Object... steps) { this.steps.addAll(Arrays.asList(steps)); }
        StocklistService service() {
            Connection conn = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "prepareStatement":
                        if (steps.isEmpty()) throw new AssertionError("Unexpected SQL: " + args[0]);
                        sql.add((String) args[0]);
                        Map<Integer, Object> params = new HashMap<>(); bindings.add(params);
                        return statement(steps.removeFirst(), params);
                    case "setAutoCommit": events.add("auto:" + args[0]); return null;
                    case "commit", "rollback": events.add(method.getName()); return null;
                    case "close": return null;
                    default: throw new AssertionError(method.getName());
                }
            });
            return new StocklistService(conn, new CurrentUser(1, "me@example.com", "me"));
        }
        PreparedStatement statement(Object step, Map<Integer, Object> params) {
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class}, (proxy, method, args) -> {
                if (method.getName().startsWith("set")) { params.put((Integer) args[0], args[1]); return null; }
                switch (method.getName()) {
                    case "executeQuery": return rows((List<?>) step);
                    case "executeUpdate": if (step instanceof SQLException error) throw error; return step;
                    case "close": return null;
                    default: throw new AssertionError(method.getName());
                }
            });
        }
        ResultSet rows(List<?> rows) {
            int[] index = {-1};
            return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "next": return ++index[0] < rows.size();
                    case "getInt", "getBoolean", "getString", "getDouble": return ((Map<?, ?>) rows.get(index[0])).get(args[0]);
                    case "close": return null;
                    default: throw new AssertionError(method.getName());
                }
            });
        }
    }
}
