package cs.toronto.edu.tui;

import com.googlecode.lanterna.gui2.MultiWindowTextGUI;
import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.terminal.DefaultTerminalFactory;
import com.googlecode.lanterna.terminal.swing.SwingTerminalFontConfiguration;
import cs.toronto.edu.Auth.AuthService;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Stock.StockService;
import cs.toronto.edu.Stocklist.StocklistService;
import cs.toronto.edu.Stocklist.ReviewService;
import cs.toronto.edu.Friends.FriendsService;
import cs.toronto.edu.Analysis.AnalysisService;
import java.io.IOException;
import java.sql.Connection;
import java.util.Locale;

/** Owns terminal lifecycle; feature screens depend on services, not JDBC. */
public final class TuiApplication {
    private final Connection connection;

    public TuiApplication(Connection connection) {
        this.connection = connection;
    }

    public void run() throws IOException, InterruptedException {
        DefaultTerminalFactory terminalFactory = new DefaultTerminalFactory()
                .setTerminalEmulatorFontConfiguration(SwingTerminalFontConfiguration.getDefaultOfSize(18))
                .setTerminalEmulatorTitle("Stock-X");
        // Windows console mode is unsupported by this Lanterna release. Prefer
        // its graphical terminal even when Maven/java has an attached console.
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            terminalFactory.setPreferTerminalEmulator(true);
        }
        try (Screen screen = terminalFactory.createScreen()) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen);
            gui.setTheme(TuiStyle.theme());
            try (UiTasks tasks = new UiTasks(gui)) {
                AuthService auth = new AuthService(connection);
                while (true) {
                    gui.setTheme(TuiStyle.theme());
                    CurrentUser user = new LoginScreen(gui, tasks, auth).show();
                    if (user == null) return;
                    gui.setTheme(TuiStyle.theme(user.username));
                    if (!new HomeScreen(gui, tasks, user, new PortfolioService(connection, user),
                            new StockService(connection), new StocklistService(connection, user),
                            new FriendsService(connection, user), new AnalysisService(connection),
                            new ReviewService(connection, user)).show()) {
                        return;
                    }
                }
            }
        }
    }
}
