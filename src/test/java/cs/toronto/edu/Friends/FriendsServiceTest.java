package cs.toronto.edu.Friends;

import cs.toronto.edu.Auth.CurrentUser;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.*;
import junit.framework.TestCase;

public class FriendsServiceTest extends TestCase {
    private static final Map<String, Object> RECEIVER = Map.of("userId", 2);

    public void testMissingDuplicateAndSelfRejectBeforeRelationshipQuery() throws Exception {
        assertFalse(new Script().service().sendRequest("", "x").success());
        assertEquals("No user found", new Script(List.of()).service().sendRequest("other", "other@example.com").message());
        assertFalse(new Script(List.of(RECEIVER, RECEIVER)).service().sendRequest("other", "other@example.com").success());
        assertFalse(new Script(List.of(Map.of("userId", 1))).service().sendRequest("me", "me@example.com").success());
    }

    public void testAcceptedAndPendingRelationshipsAreNotOverwritten() throws Exception {
        Script accepted = new Script(List.of(RECEIVER), List.of(Map.of("status", "accepted")));
        assertEquals("You are already friends with this user.", accepted.service().sendRequest("other", "other@example.com").message());
        Script outgoing = new Script(List.of(RECEIVER), List.of(Map.of("status", "pending", "requesterId", 1, "requesterEmail", "me@example.com")));
        assertEquals("You already have a pending request to this user.", outgoing.service().sendRequest("other", "other@example.com").message());
        Script incoming = new Script(List.of(RECEIVER), List.of(Map.of("status", "pending", "requesterId", 2, "requesterEmail", "other@example.com")));
        assertTrue(incoming.service().sendRequest("other", "other@example.com").message().contains("received requests"));
        assertEquals(Map.of(1, 1, 2, "me@example.com", 3, 2, 4, "other@example.com", 5, 2,
                6, "other@example.com", 7, 1, 8, "me@example.com"), incoming.bindings.get(1));
    }

    public void testDeclinedRequestCanBeSentAgainAndConcurrentConflictIsReported() throws Exception {
        Script resend = new Script(List.of(RECEIVER), List.of(Map.of("status", "declined")), 1);
        assertTrue(resend.service().sendRequest("other", "other@example.com").success());
        assertTrue(resend.sql.get(2).contains("WHERE Friends.status = 'declined'"));
        assertEquals(Map.of(1, 1, 2, "me@example.com", 3, 2, 4, "other@example.com"), resend.bindings.get(2));
        assertFalse(new Script(List.of(RECEIVER), List.of(), 0).service().sendRequest("other", "other@example.com").success());
    }

    public void testResponseIsScopedToPendingRequestAndCurrentReceiver() throws Exception {
        Script accept = new Script(1);
        assertTrue(accept.service().respondToRequest(2, "other@example.com", true).success());
        assertEquals(Map.of(1, "accepted", 2, 2, 3, "other@example.com", 4, 1, 5, "me@example.com"), accept.bindings.get(0));
        assertTrue(accept.sql.get(0).contains("AND status = 'pending'"));
        Script decline = new Script(1);
        assertTrue(decline.service().respondToRequest(2, "other@example.com", false).success());
        assertEquals("declined", decline.bindings.get(0).get(1));
        assertFalse(new Script(0).service().respondToRequest(2, "other@example.com", true).success());
    }

    public void testReceivedRequestsReturnDetachedRowsWithCompositeIdentity() throws Exception {
        Timestamp sent = Timestamp.valueOf("2026-12-03 12:30:00");
        Script script = new Script(List.of(Map.of("requesterId", 2, "requesterEmail", "other@example.com", "username", "other", "timestamp", sent)));
        var requests = script.service().getReceivedRequests();
        assertEquals(2, requests.get(0).requesterId());
        assertEquals("other@example.com", requests.get(0).requesterEmail());
        assertEquals(sent, requests.get(0).sentAt());
        assertEquals(Map.of(1, 1, 2, "me@example.com"), script.bindings.get(0));
        try { requests.clear(); fail(); } catch (UnsupportedOperationException expected) { }
        assertEquals(2, script.closes);
    }

    public void testCurrentFriendsQueryIncludesBothDirectionsAndMapsRows() throws Exception {
        Script script = new Script(List.of(Map.of("userId", 2, "username", "other", "email", "other@example.com")));
        var friends = script.service().getFriends();
        assertEquals("other", friends.get(0).username());
        assertEquals("other@example.com", friends.get(0).email());
        assertEquals(Map.of(1, 1, 2, "me@example.com", 3, 1, 4, "me@example.com"), script.bindings.get(0));
        assertTrue(script.sql.get(0).contains("UNION"));
        try { friends.clear(); fail(); } catch (UnsupportedOperationException expected) { }
    }

    public void testDatabaseErrorsPropagateAndCloseStatement() throws Exception {
        SQLException failure = new SQLException("unavailable");
        Script script = new Script(failure);
        try { script.service().respondToRequest(2, "other@example.com", true); fail(); }
        catch (SQLException expected) { assertSame(failure, expected); }
        assertEquals(1, script.closes);
    }

    private static class Script {
        final Deque<Object> steps = new ArrayDeque<>();
        final List<String> sql = new ArrayList<>();
        final List<Map<Integer, Object>> bindings = new ArrayList<>();
        int closes;
        Script(Object... steps) { this.steps.addAll(Arrays.asList(steps)); }
        FriendsService service() {
            Connection conn = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class}, (p, method, args) -> {
                if (!method.getName().equals("prepareStatement")) throw new AssertionError(method.getName());
                if (steps.isEmpty()) throw new AssertionError("Unexpected query: " + args[0]);
                sql.add((String) args[0]);
                Map<Integer, Object> params = new HashMap<>(); bindings.add(params);
                return statement(steps.removeFirst(), params);
            });
            return new FriendsService(conn, new CurrentUser(1, "me@example.com", "me"));
        }
        PreparedStatement statement(Object step, Map<Integer, Object> params) {
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class}, (p, method, args) -> {
                switch (method.getName()) {
                    case "setString", "setInt": params.put((Integer) args[0], args[1]); return null;
                    case "close": closes++; return null;
                    case "executeQuery": if (step instanceof SQLException error) throw error; return rows((List<?>) step);
                    case "executeUpdate": if (step instanceof SQLException error) throw error; return step;
                    default: throw new AssertionError(method.getName());
                }
            });
        }
        ResultSet rows(List<?> rows) {
            int[] position = {-1};
            return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class}, (p, method, args) -> {
                switch (method.getName()) {
                    case "next": return ++position[0] < rows.size();
                    case "getInt", "getString", "getTimestamp": return ((Map<?, ?>) rows.get(position[0])).get(args[0]);
                    case "close": closes++; return null;
                    default: throw new AssertionError(method.getName());
                }
            });
        }
    }
}
