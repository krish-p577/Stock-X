package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;

import com.googlecode.lanterna.gui2.MultiWindowTextGUI;
import com.googlecode.lanterna.gui2.Window;
import com.googlecode.lanterna.gui2.WindowBasedTextGUI;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Auth.AuthService;
import cs.toronto.edu.Auth.CurrentUser;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import junit.framework.TestCase;

public class LoginScreenTest extends TestCase {
    public void testSuccessfulLoginRunsOffUiThreadAndReturnsSession() throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(100, 30));
        CurrentUser expected = new CurrentUser(7, "alice@example.com", "alice");
        AtomicReference<Thread> worker = new AtomicReference<>();
        Thread uiThread = Thread.currentThread();
        AuthService auth = new AuthService(null) {
            @Override public Optional<CurrentUser> authenticate(String username, String password) {
                worker.set(Thread.currentThread());
                assertEquals("alice", username);
                assertEquals("secret", password);
                return Optional.of(expected);
            }
        };
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        for (char c : "alice".toCharArray()) handleInput(new KeyStroke(c, false, false));
                        handleInput(new KeyStroke(KeyType.Tab));
                        for (char c : "secret".toCharArray()) handleInput(new KeyStroke(c, false, false));
                        updateScreen();
                        assertFalse("Password is masked", renderedText(terminal).contains("secret"));
                        handleInput(new KeyStroke(KeyType.Tab));
                        handleInput(new KeyStroke(KeyType.Enter));
                        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
                        while (!getWindows().isEmpty() && System.nanoTime() < deadline) {
                            getGUIThread().processEventsAndUpdate();
                            Thread.sleep(5);
                        }
                        assertTrue("Successful callback closes login", getWindows().isEmpty());
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    } finally {
                        window.close();
                    }
                    return this;
                }
            };
            try (UiTasks tasks = new UiTasks(gui)) {
                assertSame(expected, new LoginScreen(gui, tasks, auth).show());
                assertNotNull(worker.get());
                assertNotSame(uiThread, worker.get());
            }
        }
    }

    public void testLoginRendersResizesAndQuitsWithoutDatabaseAccess() throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(100, 30));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override
                public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        assertTrue(renderedText(terminal).contains("stock-x / Sign in"));
                        assertTrue(renderedText(terminal).contains("// Log in \\\\"));
                        assertEquals("s", terminal.getCharacter(1, 1).getCharacterString());
                        assertEquals(TuiStyle.PURPLE, terminal.getCharacter(1, 1).getForegroundColor());
                        assertEquals(TuiStyle.BACKGROUND, terminal.getCharacter(90, 25).getBackgroundColor());
                        assertTrue(renderedText(terminal).contains("Username"));
                        terminal.setTerminalSize(new TerminalSize(70, 24));
                        screen.doResizeIfNecessary();
                        updateScreen();
                        assertTrue(renderedText(terminal).contains("Log in"));
                        // Username -> password -> login -> create account -> quit.
                        for (int i = 0; i < 4; i++) handleInput(new KeyStroke(KeyType.Tab));
                        handleInput(new KeyStroke(KeyType.Enter));
                        assertTrue("Quit closes the login screen", getWindows().isEmpty());
                    } catch (java.io.IOException e) {
                        throw new AssertionError(e);
                    } finally {
                        window.close();
                    }
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                // A null connection deliberately fails if screen construction accesses JDBC.
                assertNull(new LoginScreen(gui, tasks, new AuthService(null)).show());
            }
        }
    }

    private static String renderedText(DefaultVirtualTerminal terminal) {
        StringBuilder text = new StringBuilder();
        TerminalSize size = terminal.getTerminalSize();
        for (int y = 0; y < size.getRows(); y++) {
            for (int x = 0; x < size.getColumns(); x++) {
                text.append(terminal.getCharacter(x, y).getCharacterString());
            }
            text.append('\n');
        }
        return text.toString();
    }
}
