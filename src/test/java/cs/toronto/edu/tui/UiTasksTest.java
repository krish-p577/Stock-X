package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import junit.framework.TestCase;

public class UiTasksTest extends TestCase {
    public void testFailureRestoresPermissionStateAndAllowsRetryWithoutDuplicateWork() throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            AtomicInteger failuresShown = new AtomicInteger();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    assertEquals("Request failed", window.getTitle());
                    failuresShown.incrementAndGet();
                    addWindow(window);
                    window.close();
                    return this;
                }
            };
            gui.setTheme(TuiStyle.theme());
            Button refresh = new Button("Refresh");
            Button ownerOnly = new Button("Owner action");
            Label status = new Label("");
            AtomicInteger workCalls = new AtomicInteger();
            AtomicBoolean retryCompleted = new AtomicBoolean();
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            try (UiTasks tasks = new UiTasks(gui)) {
                tasks.submit(List.of(refresh, ownerOnly), status, () -> {
                    workCalls.incrementAndGet(); started.countDown();
                    if (!release.await(3, TimeUnit.SECONDS)) throw new AssertionError("Worker release timed out");
                    throw new SQLException("Expected connection failure");
                }, ignored -> fail("A failed request cannot succeed"), () -> ownerOnly.setEnabled(false));
                assertTrue(started.await(3, TimeUnit.SECONDS));
                assertTrue(tasks.isBusy());
                assertFalse(refresh.isEnabled());
                assertFalse(ownerOnly.isEnabled());
                tasks.submit(List.of(refresh), status, () -> { workCalls.incrementAndGet(); return true; },
                        ignored -> fail("Duplicate request was accepted"));
                release.countDown();
                pump(gui, () -> failuresShown.get() == 1);
                assertFalse(tasks.isBusy());
                assertTrue(refresh.isEnabled());
                assertFalse("Permission callback wins over generic enable", ownerOnly.isEnabled());
                assertEquals(1, workCalls.get());
                tasks.submit(List.of(refresh), status, () -> { workCalls.incrementAndGet(); return true; },
                        result -> retryCompleted.set(result));
                pump(gui, retryCompleted::get);
                assertEquals(2, workCalls.get());
                assertFalse(tasks.isBusy());
            } finally { release.countDown(); }
        }
    }

    public void testCloseWaitsForOutstandingDatabaseWork() throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen);
            UiTasks tasks = new UiTasks(gui);
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            CountDownLatch closing = new CountDownLatch(1);
            CountDownLatch closed = new CountDownLatch(1);
            AtomicBoolean databaseFinished = new AtomicBoolean();
            AtomicBoolean closedAfterDatabase = new AtomicBoolean();
            tasks.submit(List.of(new Button("Work")), new Label(""), () -> {
                started.countDown();
                if (!release.await(3, TimeUnit.SECONDS)) throw new AssertionError("Worker release timed out");
                databaseFinished.set(true); return true;
            }, ignored -> { });
            Thread closer = new Thread(() -> {
                closing.countDown(); tasks.close();
                closedAfterDatabase.set(databaseFinished.get()); closed.countDown();
            });
            try {
                assertTrue(started.await(3, TimeUnit.SECONDS));
                closer.start();
                assertTrue(closing.await(3, TimeUnit.SECONDS));
                assertFalse("Close cannot finish with active database work", closed.await(100, TimeUnit.MILLISECONDS));
                release.countDown();
                assertTrue(closed.await(3, TimeUnit.SECONDS));
                assertTrue(closedAfterDatabase.get());
            } finally {
                release.countDown(); closer.join(3000); tasks.close();
            }
        }
    }

    private static void pump(MultiWindowTextGUI gui, BooleanSupplier complete) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!complete.getAsBoolean() && System.nanoTime() < deadline) {
            gui.getGUIThread().processEventsAndUpdate(); Thread.sleep(5);
        }
        assertTrue("UI callback completed", complete.getAsBoolean());
    }
}
