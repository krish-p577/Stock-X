package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.input.*;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Analysis.AnalysisService;
import cs.toronto.edu.Friends.FriendsService;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Stock.StockService;
import cs.toronto.edu.Stocklist.*;
import java.util.List;
import java.util.concurrent.TimeUnit;
import junit.framework.TestCase;

public class NavigationExitTest extends TestCase {
    public void testHomeQuitEndsApplication() throws Exception { runExit("Quit", false, false); }
    public void testPortfolioQuitEndsApplication() throws Exception { runExit("Quit", true, false); }
    public void testPortfolioLogoutReturnsToAuthentication() throws Exception { runExit("Log out", true, true); }

    private void runExit(String action, boolean portfolio, boolean expectedLogout) throws Exception {
        CurrentUser user = new CurrentUser(1, "alice@example.com", "alice");
        PortfolioService portfolios = new PortfolioService(null, user) {
            @Override public List<PortfolioSummary> getPortfolios() { return List.of(); }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(70, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen) {
                @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
                    addWindow(window);
                    activate(window, portfolio ? "Portfolios" : action);
                    assertFalse("Exit closes home", getWindows().contains(window));
                    return this;
                }

                @Override public void waitForWindowToClose(Window window) {
                    try {
                        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                        while (!button(window.getComponent(), action).isEnabled() && System.nanoTime() < deadline) {
                            getGUIThread().processEventsAndUpdate(); Thread.sleep(5);
                        }
                        assertTrue(button(window.getComponent(), action).isEnabled());
                        activate(window, action);
                        assertFalse("Exit closes feature", getWindows().contains(window));
                    } catch (Exception e) { throw new AssertionError(e); }
                    finally { window.close(); }
                }
            };
            gui.setTheme(TuiStyle.theme("alice"));
            try (UiTasks tasks = new UiTasks(gui)) {
                assertEquals(expectedLogout, new HomeScreen(gui, tasks, user, portfolios, new StockService(null),
                        new StocklistService(null, user), new FriendsService(null, user), new AnalysisService(null),
                        new ReviewService(null, user)).show());
                assertTrue(gui.getWindows().isEmpty());
            }
        }
    }

    private static void activate(Window window, String label) {
        Button action = button(window.getComponent(), label);
        action.takeFocus(); action.handleKeyStroke(new KeyStroke(KeyType.Enter));
    }

    private static Button button(Component component, String label) {
        if (component instanceof Button button && button.getLabel().equals(label)) return button;
        if (component instanceof Container container) for (Component child : container.getChildren()) {
            Button found = button(child, label); if (found != null) return found;
        }
        return null;
    }
}
