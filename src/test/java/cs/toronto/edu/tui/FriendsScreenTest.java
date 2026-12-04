package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.gui2.table.Table;
import com.googlecode.lanterna.input.*;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Friends.FriendsService;
import cs.toronto.edu.Friends.FriendsService.*;
import java.sql.Timestamp;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import junit.framework.TestCase;

public class FriendsScreenTest extends TestCase {
    public void testAcceptUsesSelectedCompositeIdentityAndRefreshes() throws Exception {
        Thread ui = Thread.currentThread();
        AtomicInteger responses = new AtomicInteger();
        FriendsService service = new FriendsService(null, new cs.toronto.edu.Auth.CurrentUser(1, "me@example.com", "me")) {
            @Override public List<FriendRequest> getReceivedRequests() {
                return responses.get() == 0 ? List.of(request("first@example.com"), request("second@example.com")) : List.of();
            }
            @Override public OperationResult respondToRequest(int id, String email, boolean accept) {
                assertNotSame(ui, Thread.currentThread());
                assertEquals(5, id); assertEquals("second@example.com", email); assertTrue(accept);
                responses.incrementAndGet(); return new OperationResult(true, "Friend request accepted.");
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            TestGui gui = new TestGui(screen, terminal) {
                @Override void interact(Window window) throws Exception {
                    pump(() -> text().contains("first@example.com") && !tasksBusy(window));
                    Table<?> table = components(window.getComponent(), Table.class).get(0);
                    table.takeFocus(); handleInput(new KeyStroke(KeyType.ArrowDown)); updateScreen();
                    assertTrue(text().contains("Active request: [5] alice (second@example.com)"));
                    press(window, "Accept request");
                    pump(() -> text().contains("Friend request accepted.") && text().contains("Active request: none"));
                    assertEquals(1, responses.get());
                    assertFalse(button(window, "Accept request").isEnabled());
                    press(window, "Back to menu");
                }
            };
            try (UiTasks tasks = new UiTasks(gui)) { new FriendsScreen(gui, tasks, service).show(); }
        }
    }

    public void testSendBusinessFailureRetainsFormAndRetriesOnWorker() throws Exception {
        AtomicInteger sends = new AtomicInteger();
        Thread ui = Thread.currentThread();
        FriendsService service = new FriendsService(null, new cs.toronto.edu.Auth.CurrentUser(1, "me@example.com", "me")) {
            @Override public List<FriendRequest> getReceivedRequests() { return List.of(); }
            @Override public OperationResult sendRequest(String name, String email) {
                assertNotSame(ui, Thread.currentThread());
                assertEquals("alice", name); assertEquals("alice@example.com", email);
                return sends.incrementAndGet() == 1 ? new OperationResult(false, "No user found")
                        : new OperationResult(true, "Friend request sent.");
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            TestGui gui = new TestGui(screen, terminal) {
                @Override void interact(Window window) throws Exception {
                    if (window.getTitle().equals("Friends")) {
                        pump(() -> text().contains("No pending received requests."));
                        press(window, "Send request");
                        pump(() -> text().contains("Friend request sent."));
                        press(window, "Back to menu"); return;
                    }
                    press(window, "Send request"); updateScreen();
                    assertEquals(0, sends.get());
                    assertTrue(text().contains("Username and email are required."));
                    List<TextBox> fields = components(window.getComponent(), TextBox.class);
                    fields.get(0).setText(" alice "); fields.get(1).setText(" alice@example.com ");
                    press(window, "Send request");
                    pump(() -> text().contains("No user found"));
                    assertTrue(getWindows().contains(window));
                    press(window, "Send request");
                    pump(() -> !getWindows().contains(window));
                }
            };
            try (UiTasks tasks = new UiTasks(gui)) { new FriendsScreen(gui, tasks, service).show(); }
            assertEquals(2, sends.get());
        }
    }

    private static FriendRequest request(String email) {
        return new FriendRequest(5, email, "alice", Timestamp.valueOf("2026-12-03 12:00:00"));
    }

    private abstract static class TestGui extends MultiWindowTextGUI {
        private final DefaultVirtualTerminal terminal;
        TestGui(TerminalScreen screen, DefaultVirtualTerminal terminal) {
            super(screen); this.terminal = terminal; setTheme(TuiStyle.theme());
        }
        abstract void interact(Window window) throws Exception;
        @Override public void waitForWindowToClose(Window window) { run(window); }
        @Override public WindowBasedTextGUI addWindowAndWait(Window window) { addWindow(window); run(window); return this; }
        private void run(Window window) {
            try { updateScreen(); interact(window); }
            catch (Exception e) { throw new AssertionError(e); }
            finally { window.close(); }
        }
        void pump(BooleanSupplier done) throws Exception {
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            do { getGUIThread().processEventsAndUpdate(); Thread.sleep(5); }
            while (!done.getAsBoolean() && System.nanoTime() < deadline);
            assertTrue("Friends screen updated", done.getAsBoolean());
        }
        boolean tasksBusy(Window window) { return !button(window, "Back to menu").isEnabled(); }
        void press(Window window, String label) throws Exception {
            Button button = button(window, label); assertTrue(button.isEnabled());
            button.takeFocus(); handleInput(new KeyStroke(KeyType.Enter));
        }
        String text() {
            StringBuilder text = new StringBuilder();
            for (int y = 0; y < terminal.getTerminalSize().getRows(); y++) {
                for (int x = 0; x < terminal.getTerminalSize().getColumns(); x++)
                    text.append(terminal.getCharacter(x, y).getCharacterString());
                text.append('\n');
            }
            return text.toString();
        }
    }

    private static Button button(Window window, String label) {
        return components(window.getComponent(), Button.class).stream().filter(b -> b.getLabel().equals(label)).findFirst().orElseThrow();
    }
    private static <T> List<T> components(Component root, Class<T> type) {
        List<T> found = new ArrayList<>();
        if (type.isInstance(root)) found.add(type.cast(root));
        if (root instanceof Container container)
            for (Component child : container.getChildren()) found.addAll(components(child, type));
        return found;
    }
}
