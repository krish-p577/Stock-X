package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Stock.StockService;
import junit.framework.TestCase;

public class HomeScreenTest extends TestCase {
    public void testBackFromFeaturesKeepsSessionUntilLogout() throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 26));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            boolean[] stocksOpened = {false};
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    if (window.getTitle().equals("Stocks")) {
                        stocksOpened[0] = true;
                        activate(window, "Back");
                    } else {
                        activate(window, "Portfolios");
                        assertTrue("Back preserves home", getWindows().contains(window));
                        activate(window, "Stocks");
                        assertTrue("Back preserves session", getWindows().contains(window));
                        activate(window, "Log out");
                    }
                    return this;
                }

                @Override public void waitForWindowToClose(Window window) {
                    try {
                        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
                        while (!button(window.getComponent(), "Back to menu").isEnabled()
                                && System.nanoTime() < deadline) {
                            getGUIThread().processEventsAndUpdate();
                            Thread.sleep(5);
                        }
                        assertTrue(button(window.getComponent(), "Back to menu").isEnabled());
                        activate(window, "Back to menu");
                    } catch (Exception e) { throw new AssertionError(e); }
                }
            };
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                CurrentUser user = new CurrentUser(1, "a@example.com", "alice");
                PortfolioService portfolios = new PortfolioService(null, user) {
                    @Override public java.util.List<PortfolioSummary> getPortfolios() { return java.util.List.of(); }
                };
                assertTrue("Log out returns to authentication", new HomeScreen(gui, tasks, user, portfolios, new StockService(null)).show());
                assertTrue("Stocks section opened", stocksOpened[0]);
                assertTrue("All windows closed", gui.getWindows().isEmpty());
            }
        }
    }

    private static void activate(Window window, String label) {
        button(window.getComponent(), label).takeFocus();
        button(window.getComponent(), label).handleKeyStroke(new KeyStroke(KeyType.Enter));
    }

    private static Button button(Component component, String label) {
        if (component instanceof Button candidate && candidate.getLabel().equals(label)) return candidate;
        if (component instanceof Container container) {
            for (Component child : container.getChildren()) {
                Button candidate = button(child, label);
                if (candidate != null) return candidate;
            }
        }
        return null;
    }
}
