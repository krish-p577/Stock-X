package cs.toronto.edu.Stocklist;

import cs.toronto.edu.Auth.CurrentUser;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.*;
import junit.framework.TestCase;

public class ReviewServiceTest extends TestCase {
    private static final List<Map<String, Object>> FOUND = List.of(Map.of("stocklistId", 7));
    private static final List<Map<String, Object>> PUBLIC = List.of(Map.of("isPublic", true));
    private static final List<Map<String, Object>> PRIVATE = List.of(Map.of("isPublic", false));
    private static final Timestamp CREATED = Timestamp.valueOf("2026-12-04 10:00:00");
    private static final List<Map<String, Object>> REVIEW = List.of(Map.of("userId", 2,
            "email", "friend@example.com", "username", "friend", "content", "Useful list",
            "createdAt", CREATED, "modifiedAt", CREATED));

    public void testInaccessibleListDoesNotReadReviews() throws Exception {
        Script script = new Script(List.of(), PRIVATE, List.of());
        assertTrue(script.service().getReviews(7).isEmpty());
        assertEquals(3, script.sql.size());
        assertFalse(script.sql.stream().anyMatch(sql -> sql.contains("FROM Reviews")));
    }

    public void testOwnerAndPublicReadersSeeAllWithMappedIdentities() throws Exception {
        Script owner = new Script(FOUND, PRIVATE, FOUND, REVIEW);
        var reviews = owner.service().getReviews(7);
        assertEquals(2, reviews.get(0).userId());
        assertEquals("friend@example.com", reviews.get(0).email());
        assertEquals("Useful list", reviews.get(0).content());
        assertEquals(CREATED, reviews.get(0).createdAt());
        assertEquals(Map.of(1, 7), owner.bindings.get(3));
        assertFalse(owner.sql.get(3).contains("AND r.userId = ?"));
        try { reviews.clear(); fail("Rows must be detached and immutable"); }
        catch (UnsupportedOperationException expected) { }
        Script publicReader = new Script(List.of(), PUBLIC, PUBLIC, REVIEW);
        assertEquals(1, publicReader.service().getReviews(7).size());
        assertEquals(Map.of(1, 7), publicReader.bindings.get(3));
    }

    public void testPrivateSharedReaderCanOnlyReadOwnReview() throws Exception {
        Script script = new Script(List.of(), PRIVATE, FOUND, PRIVATE, List.of(),
                List.of(Map.of("userId", 1, "email", "me@example.com", "username", "me", "content", "Own review")));
        var review = script.service().getReviews(7).get(0);
        assertEquals(1, review.userId());
        assertNull(review.createdAt());
        assertNull(review.modifiedAt());
        assertTrue(script.sql.get(5).contains("AND r.userId = ? AND r.email = ?"));
        assertEquals(Map.of(1, 7, 2, 1, 3, "me@example.com"), script.bindings.get(5));
    }

    public void testWriteGuardsAccessAndContentBeforeMutating() throws Exception {
        assertFalse(new Script(List.of(), PRIVATE, List.of()).service().writeReview(7, "text").success());
        Script empty = new Script(FOUND);
        assertEquals("Review cannot be empty.", empty.service().writeReview(7, "").message());
        assertEquals(1, empty.sql.size());
        Script oversized = new Script(FOUND);
        assertFalse(oversized.service().writeReview(7, "x".repeat(4001)).success());
        assertEquals(1, oversized.sql.size());
    }

    public void testWriteInsertAndUpdateUseCurrentCompositeIdentity() throws Exception {
        Script insert = new Script(FOUND, List.of(), 1);
        assertEquals("Review posted.", insert.service().writeReview(7, "x".repeat(4000)).message());
        assertTrue(insert.sql.get(2).startsWith("INSERT INTO Reviews"));
        assertEquals(Map.of(1, 1, 2, "me@example.com", 3, 7, 4, "x".repeat(4000)), insert.bindings.get(2));
        Script update = new Script(FOUND, List.of(Map.of("content", "old")), 1);
        assertTrue(update.service().writeReview(7, "new").success());
        assertTrue(update.sql.get(2).contains("modifiedAt = now()"));
        assertFalse(update.sql.get(2).contains("createdAt ="));
        assertEquals(Map.of(1, "new", 2, 7, 3, 1, 4, "me@example.com"), update.bindings.get(2));
    }

    public void testOwnDeletionRemainsScopedEvenWithoutCurrentListAccess() throws Exception {
        Script deleted = new Script(1);
        assertTrue(deleted.service().deleteMyReview(7).success());
        assertEquals(Map.of(1, 7, 2, 1, 3, "me@example.com"), deleted.bindings.get(0));
        assertEquals(1, deleted.sql.size());
        assertFalse(new Script(0).service().deleteMyReview(7).success());
    }

    public void testSelectedModerationRequiresOwnerAndUsesExactReviewerIdentity() throws Exception {
        Script denied = new Script(List.of());
        assertFalse(denied.service().deleteReviewOnMyList(7, 2, "other@example.com").success());
        assertEquals(1, denied.sql.size());
        Script allowed = new Script(FOUND, 1);
        assertTrue(allowed.service().deleteReviewOnMyList(7, 2, "other@example.com").success());
        assertEquals(Map.of(1, 7, 2, 2, 3, "other@example.com"), allowed.bindings.get(1));
        assertFalse(new Script(FOUND, 0).service().deleteReviewOnMyList(7, 2, "other@example.com").success());
    }

    public void testUsernameModerationRetainsCliLookupAndMessages() throws Exception {
        assertFalse(new Script(FOUND, List.of()).service().deleteReviewOnMyList(7, "missing").success());
        Script allowed = new Script(FOUND, List.of(Map.of("userId", 2, "email", "friend@example.com", "username", "friend")), 1);
        assertEquals("Removed friend's review.", allowed.service().deleteReviewOnMyList(7, "friend").message());
        assertEquals(Map.of(1, 7, 2, 2, 3, "friend@example.com"), allowed.bindings.get(2));
    }

    public void testSqlFailurePropagatesAndResourcesClose() throws Exception {
        SQLException failure = new SQLException("write failed");
        Script script = new Script(FOUND, List.of(), failure);
        try { script.service().writeReview(7, "text"); fail(); }
        catch (SQLException expected) { assertSame(failure, expected); }
        assertEquals(5, script.closes);
    }

    private static final class Script {
        final Deque<Object> steps = new ArrayDeque<>();
        final List<String> sql = new ArrayList<>();
        final List<Map<Integer, Object>> bindings = new ArrayList<>();
        int closes;
        Script(Object... steps) { this.steps.addAll(Arrays.asList(steps)); }
        ReviewService service() {
            Connection conn = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                if (!method.getName().equals("prepareStatement")) throw new AssertionError(method.getName());
                if (steps.isEmpty()) throw new AssertionError("Unexpected SQL: " + args[0]);
                sql.add((String) args[0]);
                Map<Integer, Object> params = new HashMap<>(); bindings.add(params);
                return statement(steps.removeFirst(), params);
            });
            return new ReviewService(conn, new CurrentUser(1, "me@example.com", "me"));
        }
        PreparedStatement statement(Object step, Map<Integer, Object> params) {
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class}, (proxy, method, args) -> {
                if (method.getName().startsWith("set")) { params.put((Integer) args[0], args[1]); return null; }
                switch (method.getName()) {
                    case "executeQuery": if (step instanceof SQLException e) throw e; return rows((List<?>) step);
                    case "executeUpdate": if (step instanceof SQLException e) throw e; return step;
                    case "close": closes++; return null;
                    default: throw new AssertionError(method.getName());
                }
            });
        }
        ResultSet rows(List<?> rows) {
            int[] index = {-1};
            return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "next": return ++index[0] < rows.size();
                    case "getInt", "getBoolean", "getString", "getTimestamp": return ((Map<?, ?>) rows.get(index[0])).get(args[0]);
                    case "close": closes++; return null;
                    default: throw new AssertionError(method.getName());
                }
            });
        }
    }
}
