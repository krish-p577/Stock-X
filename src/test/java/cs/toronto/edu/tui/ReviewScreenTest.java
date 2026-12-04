package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.input.*;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Stocklist.ReviewService;
import cs.toronto.edu.Stocklist.ReviewService.*;
import cs.toronto.edu.Stocklist.StocklistService.StocklistSummary;
import java.sql.Timestamp;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import junit.framework.TestCase;

public class ReviewScreenTest extends TestCase {
    public void testDeleteOwnReviewByIdCancelsWithoutDatabaseAccess() throws Exception {
        runDeleteOwnById(false);
    }

    public void testDeleteOwnReviewByIdUsesExactIdOnWorker() throws Exception {
        runDeleteOwnById(true);
    }

    private void runDeleteOwnById(boolean confirm) throws Exception {
        AtomicInteger calls = new AtomicInteger();
        Thread ui = Thread.currentThread();
        ReviewService service = new ReviewService(null, USER) {
            @Override public OperationResult deleteMyReview(int stocklistId) {
                assertNotSame(ui, Thread.currentThread()); assertEquals(42, stocklistId);
                calls.incrementAndGet(); return new OperationResult(true, "Your review was deleted.");
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(70, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        if (window.getTitle().equals("Delete my review by ID")) {
                            TextBox id = find(window.getComponent(), TextBox.class);
                            id.setText("-1"); activate(window, "Continue"); updateScreen();
                            assertTrue(text(terminal).contains("Enter a positive stocklist ID."));
                            assertEquals(0, calls.get());
                            id.setText("42"); activate(window, "Continue");
                            if (!confirm) activate(window, "Back");
                        } else {
                            assertTrue(text(terminal).contains("stocklist [42]"));
                            assertEquals("Cancel", ((Button) window.getFocusedInteractable()).getLabel());
                            if (confirm) {
                                activate(window, "Confirm delete");
                                pump(this, () -> !getWindows().contains(window));
                            } else {
                                handleInput(new KeyStroke(KeyType.Enter));
                                assertFalse(getWindows().contains(window));
                            }
                        }
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme("alice"));
            try (UiTasks tasks = new UiTasks(gui)) {
                String result = ReviewForms.deleteOwnById(gui, tasks, service);
                assertEquals(confirm ? "Your review was deleted." : null, result);
                assertEquals(confirm ? 1 : 0, calls.get());
            }
        }
    }

    public void testLongReviewScrollsAndBackRemainsVisibleAfterResize() throws Exception {
        String content = ("A long review line " + "x".repeat(100) + "\n").repeat(30) + "FINAL REVIEW LINE";
        Review review = new Review(2, "other@example.com", "reviewer", content, TIME, TIME);
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        TextBox reader = find(window.getComponent(), TextBox.class);
                        assertTrue(reader.isReadOnly());
                        assertEquals(content, reader.getText());
                        assertTrue(text(terminal).contains("// Back"));
                        terminal.setTerminalSize(new TerminalSize(70, 24));
                        screen.doResizeIfNecessary(); updateScreen();
                        assertTrue(text(terminal).contains("// Back"));
                        reader.takeFocus();
                        for (int i = 0; i < 35; i++) handleInput(new KeyStroke(KeyType.ArrowDown));
                        updateScreen();
                        assertTrue("Long reviews scroll vertically", reader.getRenderer().getViewTopLeft().getRow() > 0);
                        assertTrue("Last line remains reachable at " + reader.getRenderer().getViewTopLeft()
                                + "\n" + text(terminal), text(terminal).contains("FINAL REVIEW LINE"));
                        activate(window, "Back");
                        assertFalse(getWindows().contains(window));
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme("alice"));
            try (UiTasks tasks = new UiTasks(gui)) {
                new ReviewForms(gui, tasks, new ReviewService(null, USER), LIST).read(review);
            }
        }
    }

    private static final CurrentUser USER = new CurrentUser(1, "alice@example.com", "same-name");
    private static final Timestamp TIME = Timestamp.valueOf("2026-12-04 12:00:00");
    private static final Review OWN = new Review(1, USER.email, "same-name", "My original review", TIME, TIME);
    private static final Review OTHER = new Review(2, "other@example.com", "same-name", "Someone else's review", TIME, TIME);
    private static final StocklistSummary LIST = new StocklistSummary(7, "Market", "bob", "public", false);

    public void testOwnEditorUsesCompositeIdentityAndRetainsFailedInput() throws Exception {
        AtomicInteger writes = new AtomicInteger();
        Thread ui = Thread.currentThread();
        ReviewService service = new ReviewService(null, USER) {
            @Override public List<Review> getReviews(int id) { return List.of(OTHER, OWN); }
            @Override public OperationResult writeReview(int id, String content) {
                assertNotSame(ui, Thread.currentThread()); assertEquals(7, id);
                assertEquals("My updated review", content);
                return writes.incrementAndGet() == 1 ? new OperationResult(false, "Retry this review.")
                        : new OperationResult(true, "Review updated.");
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public void waitForWindowToClose(Window window) {
                    try {
                        pump(this, () -> button(window.getComponent(), "Delete my review").isEnabled());
                        assertFalse(button(window.getComponent(), "Remove selected review").isEnabled());
                        activate(window, "Write/edit my review");
                        pump(this, () -> writes.get() == 2 && text(terminal).contains("Review updated."));
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                }
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        TextBox editor = find(window.getComponent(), TextBox.class);
                        assertEquals("My original review", editor.getText());
                        editor.setText("My updated review"); activate(window, "Save review");
                        pump(this, () -> text(terminal).contains("Retry this review."));
                        assertTrue(getWindows().contains(window));
                        assertEquals("My updated review", editor.getText());
                        activate(window, "Save review");
                        pump(this, () -> !getWindows().contains(window));
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) { new ReviewScreen(gui, tasks, service, USER, LIST).show(); }
        }
    }

    public void testDeleteDefaultsToCancelWithoutServiceCall() throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        assertTrue(text(terminal).contains("other@example.com"));
                        handleInput(new KeyStroke(KeyType.Enter));
                        assertFalse(getWindows().contains(window));
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                assertNull(new ReviewForms(gui, tasks, new ReviewService(null, USER), LIST).delete(OTHER, false));
            }
        }
    }

    public void testOwnerModerationUsesSelectedReviewerIdAndEmail() throws Exception {
        AtomicInteger deletes = new AtomicInteger();
        AtomicInteger loads = new AtomicInteger();
        Review second = new Review(OTHER.userId(), "second@example.com", OTHER.username(), "Second", TIME, TIME);
        ReviewService service = new ReviewService(null, USER) {
            @Override public List<Review> getReviews(int id) {
                return loads.incrementAndGet() == 1 ? List.of(OTHER, second) : List.of(OTHER);
            }
            @Override public OperationResult deleteReviewOnMyList(int id, int reviewerId, String email) {
                assertEquals(7, id); assertEquals(2, reviewerId); assertEquals("second@example.com", email);
                deletes.incrementAndGet(); return new OperationResult(true, "Review removed.");
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public void waitForWindowToClose(Window window) {
                    try {
                        pump(this, () -> button(window.getComponent(), "Remove selected review").isEnabled());
                        handleInput(new KeyStroke(KeyType.ArrowDown));
                        updateScreen();
                        assertTrue(text(terminal).contains("second@example.com"));
                        activate(window, "Remove selected review");
                        pump(this, () -> loads.get() == 2 && text(terminal).contains("Review removed."));
                        assertEquals(1, deletes.get());
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                }
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        assertTrue(text(terminal).contains("second@example.com"));
                        activate(window, "Confirm delete");
                        pump(this, () -> !getWindows().contains(window));
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                new ReviewScreen(gui, tasks, service, USER, new StocklistSummary(7, "Market", "alice", "public", true)).show();
            }
        }
    }

    private static void pump(MultiWindowTextGUI gui, java.util.function.BooleanSupplier done) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
        do { gui.getGUIThread().processEventsAndUpdate(); Thread.sleep(5); }
        while (!done.getAsBoolean() && System.nanoTime() < deadline);
        assertTrue("Review callback completed", done.getAsBoolean());
    }

    private static void activate(Window window, String label) {
        Button control = button(window.getComponent(), label);
        control.takeFocus(); control.handleKeyStroke(new KeyStroke(KeyType.Enter));
    }

    private static Button button(Component component, String label) {
        if (component instanceof Button button && button.getLabel().equals(label)) return button;
        if (component instanceof Container container) for (Component child : container.getChildren()) {
            Button found = button(child, label); if (found != null) return found;
        }
        return null;
    }

    private static <T> T find(Component component, Class<T> type) {
        if (type.isInstance(component)) return type.cast(component);
        if (component instanceof Container container) for (Component child : container.getChildren()) {
            T found = find(child, type); if (found != null) return found;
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
