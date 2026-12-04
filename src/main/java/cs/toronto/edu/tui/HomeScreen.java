package cs.toronto.edu.tui;

import com.googlecode.lanterna.gui2.*;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Stock.StockService;
import cs.toronto.edu.Stocklist.StocklistService;
import cs.toronto.edu.Friends.FriendsService;

/** Feature navigation for the signed-in session. */
final class HomeScreen {
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final CurrentUser user;
    private final PortfolioService portfolios;
    private final StockService stocks;
    private final StocklistService stocklists;
    private final FriendsService friends;
    private boolean logout;

    HomeScreen(MultiWindowTextGUI gui, UiTasks tasks, CurrentUser user,
            PortfolioService portfolios, StockService stocks, StocklistService stocklists, FriendsService friends) {
        this.gui = gui;
        this.tasks = tasks;
        this.user = user;
        this.portfolios = portfolios;
        this.stocks = stocks;
        this.stocklists = stocklists;
        this.friends = friends;
    }

    boolean show() {
        BasicWindow window = TuiStyle.page("Stock-X");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / " + user.username));
        panel.addComponent(new Label("Choose a section. Tab: move | Enter: open"));
        panel.addComponent(new EmptySpace());
        panel.addComponent(new Button("Portfolios", () -> {
            PortfolioScreen.Navigation result = new PortfolioScreen(gui, tasks, portfolios, user).show();
            if (result != PortfolioScreen.Navigation.BACK) {
                logout = result == PortfolioScreen.Navigation.LOGOUT;
                window.close();
            }
        }));
        panel.addComponent(new Button("Stocks", () -> new StockScreen(gui, tasks, stocks).show()));
        panel.addComponent(new Button("Stocklists", () -> new StocklistScreen(gui, tasks, stocklists).show()));
        panel.addComponent(new Button("Friends", () -> new FriendsScreen(gui, tasks, friends).show()));
        panel.addComponent(new EmptySpace());
        panel.addComponent(new Button("Log out", () -> { logout = true; window.close(); }));
        panel.addComponent(new Button("Quit", window::close));
        window.setComponent(panel);
        gui.addWindowAndWait(window);
        return logout;
    }
}
