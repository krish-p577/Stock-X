package cs.toronto.edu.Auth;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import junit.framework.TestCase;

public class AuthServiceTest extends TestCase {
    public void testSuccessfulAuthenticationMapsUserAndClosesResources() throws Exception {
        Database db = new Database();
        db.hasUser = true;
        CurrentUser user = new AuthService(db.connection()).authenticate("alice", "secret").orElseThrow();
        assertEquals(7, user.userId);
        assertEquals("alice@example.com", user.email);
        assertEquals("alice", user.username);
        assertEquals("alice", db.parameters.get(1));
        assertEquals("secret", db.parameters.get(2));
        assertTrue(db.statementClosed);
        assertTrue(db.resultClosed);
    }

    public void testIncorrectCredentialsReturnEmpty() throws Exception {
        Database db = new Database();
        assertTrue(new AuthService(db.connection()).authenticate("unknown", "wrong").isEmpty());
        assertTrue(db.statementClosed);
        assertTrue(db.resultClosed);
    }

    public void testRegistrationReportsDuplicateAndPropagatesOtherFailures() throws Exception {
        Database db = new Database();
        AuthService service = new AuthService(db.connection());
        assertTrue(service.register("alice", "alice@example.com", "secret"));
        assertEquals("alice@example.com", db.parameters.get(2));
        assertEquals("secret", db.parameters.get(3));
        db.failure = new SQLException("duplicate", "23505");
        assertFalse(service.register("alice", "alice@example.com", "secret"));
        db.failure = new SQLException("unavailable", "08006");
        try {
            service.register("alice", "alice@example.com", "secret");
            fail("Database failures must propagate");
        } catch (SQLException e) {
            assertSame(db.failure, e);
        }
    }

    private static class Database {
        final Map<Integer, String> parameters = new HashMap<>();
        boolean hasUser;
        boolean statementClosed;
        boolean resultClosed;
        SQLException failure;

        Connection connection() {
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("prepareStatement")) return statement();
                        throw new UnsupportedOperationException(method.getName());
                    });
        }

        PreparedStatement statement() {
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "setString": parameters.put((Integer) args[0], (String) args[1]); return null;
                            case "executeQuery": return result();
                            case "executeUpdate": if (failure != null) throw failure; return 1;
                            case "close": statementClosed = true; return null;
                            default: throw new UnsupportedOperationException(method.getName());
                        }
                    });
        }

        ResultSet result() {
            return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "next": return hasUser;
                            case "getInt": return 7;
                            case "getString": return args[0].equals("email") ? "alice@example.com" : "alice";
                            case "close": resultClosed = true; return null;
                            default: throw new UnsupportedOperationException(method.getName());
                        }
                    });
        }
    }
}
