package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.input.*;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Portfolio.PortfolioService.*;
import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicInteger;
import junit.framework.TestCase;

public class PortfolioScreenTest extends TestCase {
    public void testActivePortfolioFollowsArrowsAndSurvivesRefreshReordering() throws Exception {
        AtomicInteger loads = new AtomicInteger();
        PortfolioSummary first = new PortfolioSummary(7, "Savings", BigDecimal.ZERO);
        PortfolioSummary second = new PortfolioSummary(9, "Trading", BigDecimal.TEN);
        PortfolioService service = new PortfolioService(null, null) {
            @Override public java.util.List<PortfolioSummary> getPortfolios() {
                return loads.incrementAndGet() == 1 ? java.util.List.of(first, second)
                        : java.util.List.of(second, first);
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 26));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public void waitForWindowToClose(Window window) {
                    try {
                        pump(() -> text(terminal).contains("Active portfolio: [7] Savings"));
                        handleInput(new KeyStroke(KeyType.ArrowDown));
                        updateScreen();
                        assertTrue(text(terminal).contains("Active portfolio: [9] Trading"));
                        assertTrue(text(terminal).contains("Portfolios"));
                        // Move past Create, View, Deposit, Withdraw, Buy, Sell, Transfer to Refresh.
                        for (int i = 0; i < 8; i++) handleInput(new KeyStroke(KeyType.Tab));
                        updateScreen();
                        assertTrue("Selection stays visible outside the table",
                                text(terminal).contains("Active portfolio: [9] Trading"));
                        handleInput(new KeyStroke(KeyType.Enter));
                        pump(() -> loads.get() == 2 && text(terminal).contains("Active portfolio: [9] Trading")
                                && text(terminal).indexOf("Trading") < text(terminal).indexOf("Savings"));
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                }
                private void pump(java.util.function.BooleanSupplier done) throws Exception {
                    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
                    do { getGUIThread().processEventsAndUpdate(); Thread.sleep(5); }
                    while (!done.getAsBoolean() && System.nanoTime() < deadline);
                    assertTrue("Portfolio screen updated", done.getAsBoolean());
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                new PortfolioScreen(gui, tasks, service,
                        new cs.toronto.edu.Auth.CurrentUser(1, "a@example.com", "alice")).show();
            }
        }
    }

    public void testCreateUsesWorkerAndReturnsOutcome() throws Exception {
        Thread ui = Thread.currentThread();
        AtomicInteger calls = new AtomicInteger();
        PortfolioService service = new PortfolioService(null, null) {
            @Override public int createPortfolio(String name) {
                assertNotSame(ui, Thread.currentThread());
                assertEquals("Savings", name); calls.incrementAndGet(); return 17;
            }
        };
        runForm(service, true, "Savings", calls);
    }

    public void testBusinessFailureKeepsFormOpenAndCanRetry() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        PortfolioService service = new PortfolioService(null, null) {
            @Override public OperationResult withdrawPortfolio(int id, BigDecimal amount) {
                assertEquals(7, id); assertEquals(new BigDecimal("25.50"), amount);
                return calls.incrementAndGet() == 1
                        ? new OperationResult(false, "Insufficient funds.")
                        : new OperationResult(true, "Withdrew $25.50");
            }
        };
        runForm(service, false, "25.50", calls);
    }

    private void runForm(PortfolioService service, boolean create, String input, AtomicInteger calls) throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(70, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    try {
                        updateScreen();
                        for (char c : input.toCharArray()) handleInput(new KeyStroke(c, false, false));
                        handleInput(new KeyStroke(KeyType.Tab));
                        handleInput(new KeyStroke(KeyType.Enter));
                        if (!create) {
                            pumpUntil(() -> calls.get() >= 1 && text(terminal).contains("Insufficient funds."));
                            assertFalse("Business failure leaves form open", getWindows().isEmpty());
                            handleInput(new KeyStroke(KeyType.Tab));
                            handleInput(new KeyStroke(KeyType.Enter));
                        }
                        pumpUntil(() -> getWindows().isEmpty());
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                    return this;
                }
                private void pumpUntil(java.util.function.BooleanSupplier done) throws Exception {
                    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
                    while (!done.getAsBoolean() && System.nanoTime() < deadline) {
                        getGUIThread().processEventsAndUpdate(); Thread.sleep(5);
                    }
                    assertTrue("UI callback completed", done.getAsBoolean());
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                PortfolioForms forms = new PortfolioForms(gui, tasks, service);
                String outcome = create ? forms.create()
                        : forms.cash(new PortfolioSummary(7, "Savings", BigDecimal.ZERO), false);
                assertEquals(create ? "Created portfolio 17." : "Withdrew $25.50", outcome);
                assertEquals(create ? 1 : 2, calls.get());
            }
        }
    }

    private static String text(DefaultVirtualTerminal terminal) {
        StringBuilder text = new StringBuilder();
        for (int y = 0; y < terminal.getTerminalSize().getRows(); y++) {
            for (int x = 0; x < terminal.getTerminalSize().getColumns(); x++)
                text.append(terminal.getCharacter(x, y).getCharacterString());
            text.append('\n');
        }
        return text.toString();
    }
}
