package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.input.*;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Stocklist.StocklistService;
import cs.toronto.edu.Stocklist.StocklistService.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import junit.framework.TestCase;

public class StocklistScreenTest extends TestCase {
    private static final StocklistSummary OWN = new StocklistSummary(7, "Watchlist", "alice", "private", true);
    private static final StocklistSummary PUBLIC = new StocklistSummary(9, "Market", "bob", "public", false);

    public void testSelectionPreservesIdentityAndDisablesNonownerActions() throws Exception {
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger reviewed = new AtomicInteger(-1);
        StocklistService service = new StocklistService(null, null) {
            @Override public List<StocklistSummary> getAccessibleStocklists() {
                return loads.incrementAndGet() == 1 ? List.of(OWN, PUBLIC) : List.of(PUBLIC, OWN);
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public void waitForWindowToClose(Window window) {
                    try {
                        if (window.getTitle().equals("Reviews")) {
                            pump(this, () -> text(terminal).contains("No reviews to show."));
                            assertEquals(9, reviewed.get());
                            activate(window, "Back to stocklists");
                            return;
                        }
                        pump(this, () -> text(terminal).contains("Active stocklist: [7] Watchlist (owner)"));
                        assertTrue(button(window.getComponent(), "Add stock").isEnabled());
                        handleInput(new KeyStroke(KeyType.ArrowDown));
                        updateScreen();
                        assertTrue(text(terminal).contains("Active stocklist: [9] Market (view only)"));
                        assertFalse(button(window.getComponent(), "Add stock").isEnabled());
                        assertFalse(button(window.getComponent(), "Delete stocklist").isEnabled());
                        assertTrue(button(window.getComponent(), "View selected").isEnabled());
                        activate(window, "Refresh");
                        pump(this, () -> loads.get() == 2 && text(terminal).indexOf("Market") < text(terminal).indexOf("Watchlist"));
                        assertTrue(text(terminal).contains("Active stocklist: [9] Market (view only)"));
                        assertFalse(button(window.getComponent(), "Share with friend").isEnabled());
                        assertTrue(button(window.getComponent(), "Reviews").isEnabled());
                        activate(window, "Reviews");
                        assertEquals(9, reviewed.get());
                        activate(window, "Back to menu");
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                var user = new cs.toronto.edu.Auth.CurrentUser(1, "alice@example.com", "alice");
                new StocklistScreen(gui, tasks, service,
                        new cs.toronto.edu.Stocklist.ReviewService(null, user) {
                            @Override public List<Review> getReviews(int stocklistId) {
                                reviewed.set(stocklistId); return List.of();
                            }
                        }, user).show();
            }
        }
    }

    public void testDeleteDefaultsToCancelWithoutDatabaseAccess() throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        assertTrue(text(terminal).contains("Stocklist [7]: Watchlist"));
                        assertTrue(text(terminal).contains("Confirm delete"));
                        handleInput(new KeyStroke(KeyType.Enter));
                        assertTrue(getWindows().isEmpty());
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                assertNull(new StocklistForms(gui, tasks, new StocklistService(null, null)).delete(OWN));
            }
        }
    }

    public void testSharingFailureRetainsFormAndRetriesOnWorker() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        Thread ui = Thread.currentThread();
        StocklistService service = new StocklistService(null, null) {
            @Override public OperationResult shareWithFriend(int id, String username) {
                assertNotSame(ui, Thread.currentThread());
                assertEquals(7, id); assertEquals("bob", username);
                return calls.incrementAndGet() == 1 ? new OperationResult(false, "Only friends can view this list.")
                        : new OperationResult(true, "Shared list 7 with bob.");
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        for (char c : "bob".toCharArray()) handleInput(new KeyStroke(c, false, false));
                        handleInput(new KeyStroke(KeyType.Tab)); handleInput(new KeyStroke(KeyType.Enter));
                        pump(this, () -> text(terminal).contains("Only friends can view this list."));
                        assertFalse(getWindows().isEmpty());
                        handleInput(new KeyStroke(KeyType.Tab)); handleInput(new KeyStroke(KeyType.Enter));
                        pump(this, () -> getWindows().isEmpty());
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                assertEquals("Shared list 7 with bob.", new StocklistForms(gui, tasks, service).share(OWN, true));
                assertEquals(2, calls.get());
            }
        }
    }

    private static void pump(MultiWindowTextGUI gui, java.util.function.BooleanSupplier done) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
        do { gui.getGUIThread().processEventsAndUpdate(); Thread.sleep(5); }
        while (!done.getAsBoolean() && System.nanoTime() < deadline);
        assertTrue("Screen callback completed", done.getAsBoolean());
    }

    private static void activate(Window window, String label) {
        Button button = button(window.getComponent(), label);
        button.takeFocus(); button.handleKeyStroke(new KeyStroke(KeyType.Enter));
    }

    private static Button button(Component component, String label) {
        if (component instanceof Button candidate && candidate.getLabel().equals(label)) return candidate;
        if (component instanceof Container container) for (Component child : container.getChildren()) {
            Button result = button(child, label); if (result != null) return result;
        }
        return null;
    }

    private static String text(DefaultVirtualTerminal terminal) {
        StringBuilder result = new StringBuilder();
        for (int y = 0; y < terminal.getTerminalSize().getRows(); y++) {
            for (int x = 0; x < terminal.getTerminalSize().getColumns(); x++)
                result.append(terminal.getCharacter(x, y).getCharacterString());
            result.append('\n');
        }
        return result.toString();
    }
}
