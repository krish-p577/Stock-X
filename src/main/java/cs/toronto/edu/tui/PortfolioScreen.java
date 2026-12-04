package cs.toronto.edu.tui;

import com.googlecode.lanterna.gui2.*;

import com.googlecode.lanterna.gui2.table.Table;
import com.googlecode.lanterna.gui2.table.DefaultTableCellRenderer;
import com.googlecode.lanterna.input.KeyStroke;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Portfolio.PortfolioService.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

import java.util.List;

final class PortfolioScreen {
    enum Navigation { BACK, LOGOUT, QUIT }
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final PortfolioService service;
    private final CurrentUser user;
    private Navigation navigation = Navigation.BACK;

    PortfolioScreen(MultiWindowTextGUI gui, UiTasks tasks, PortfolioService service, CurrentUser user) {
        this.gui = gui; this.tasks = tasks; this.service = service; this.user = user;
    }

    Navigation show() {
        BasicWindow window = TuiStyle.page("STOCK-X / " + user.username);
        Panel content = new Panel(new LinearLayout(Direction.VERTICAL));
        content.addComponent(TuiStyle.heading("stock-x / portfolios / " + user.username));
        content.addComponent(new Label("Up/Down: choose portfolio | Tab: move to actions | Enter: view"));
        Label active = new Label("Active portfolio: none").setForegroundColor(TuiStyle.BLUE);
        Table<String> table = new Table<>("ID", "Portfolio", "Cash") {
            private void updateActive() {
                int row = getSelectedRow();
                active.setText(row >= 0 && row < getTableModel().getRowCount()
                        ? "Active portfolio: [" + getTableModel().getCell(0, row) + "] "
                                + getTableModel().getCell(1, row)
                        : "Active portfolio: none");
            }

            @Override public synchronized Table<String> setSelectedRow(int row) {
                super.setSelectedRow(row);
                updateActive();
                return this;
            }

            @Override public Interactable.Result handleKeyStroke(KeyStroke key) {
                Interactable.Result result = super.handleKeyStroke(key);
                updateActive();
                return result;
            }
        };
        table.setCellSelection(false);
        table.setEscapeByArrowKey(false);
        table.setTableCellRenderer(new DefaultTableCellRenderer<>() {
            @Override protected void applyStyle(Table<String> owner, String value, int column,
                    int row, boolean selected, TextGUIGraphics graphics) {
                super.applyStyle(owner, value, column, row, selected, graphics);
                if (row == owner.getSelectedRow()) {
                    graphics.setForegroundColor(TuiStyle.BLUE).setBackgroundColor(TuiStyle.SELECTION);
                }
            }
        });
        table.setVisibleRows(8);
        content.addComponent(table.withBorder(Borders.singleLine("Portfolios")));
        content.addComponent(active);
        Label status = new Label("Tab: move focus | Enter: select");
        Button view = new Button("View selected");
        Button refresh = new Button("Refresh");
        Button signOut = new Button("Log out", () -> { navigation = Navigation.LOGOUT; window.close(); });
        Button quit = new Button("Quit", () -> { navigation = Navigation.QUIT; window.close(); });
        Button back = new Button("Back to menu", window::close);
        PortfolioForms forms = new PortfolioForms(gui, tasks, service);
        Button create = new Button("Create portfolio");
        Button deposit = new Button("Deposit");
        Button withdraw = new Button("Withdraw");
        Button buy = new Button("Buy stock");
        Button sell = new Button("Sell stock");
        Button transfer = new Button("Transfer cash");
        List<Button> controls = List.of(create, view, deposit, withdraw, buy, sell, transfer, refresh, signOut, quit, back);
        List<PortfolioSummary> portfolios = new java.util.ArrayList<>();
        String[] outcome = {null};
        Runnable load = () -> tasks.submit(controls, status, service::getPortfolios, rows -> {
            int previousRow = table.getSelectedRow();
            String previousId = previousRow >= 0 && previousRow < table.getTableModel().getRowCount()
                    ? table.getTableModel().getCell(0, previousRow) : null;
            portfolios.clear(); portfolios.addAll(rows);
            table.getTableModel().clear();
            for (PortfolioSummary row : rows) {
                table.getTableModel().addRow(Integer.toString(row.id()), row.name(), money(row.cash()));
            }
            int selectedRow = 0;
            for (int i = 0; i < rows.size(); i++) {
                if (Integer.toString(rows.get(i).id()).equals(previousId)) selectedRow = i;
            }
            if (!rows.isEmpty()) table.setSelectedRow(selectedRow);
            else active.setText("Active portfolio: none");
            if (rows.isEmpty()) status.setText("No portfolios yet. Choose Create portfolio to get started.");
            if (outcome[0] != null) { status.setText(outcome[0]); outcome[0] = null; }
        });
        refresh.addListener(button -> load.run());
        java.util.function.Consumer<String> completed = message -> {
            if (message != null) { outcome[0] = message; load.run(); }
        };
        java.util.function.Consumer<java.util.function.Function<PortfolioSummary, String>> selected = action -> {
            int row = table.getSelectedRow();
            if (row < 0 || row >= portfolios.size()) { status.setText("Select a portfolio first."); return; }
            completed.accept(action.apply(portfolios.get(row)));
        };
        create.addListener(button -> completed.accept(forms.create()));
        deposit.addListener(button -> selected.accept(p -> forms.cash(p, true)));
        withdraw.addListener(button -> selected.accept(p -> forms.cash(p, false)));
        buy.addListener(button -> selected.accept(p -> forms.trade(p, true)));
        sell.addListener(button -> selected.accept(p -> forms.trade(p, false)));
        transfer.addListener(button -> selected.accept(p -> forms.transfer(p)));
        Runnable open = () -> {
            int row = table.getSelectedRow();
            if (row < 0 || row >= table.getTableModel().getRowCount()) return;
            int id = Integer.parseInt(table.getTableModel().getCell(0, row));
            tasks.submit(controls, status, () -> service.getPortfolio(id), result -> {
                if (result.isPresent()) details(result.get());
                else TuiStyle.message(gui, "Unavailable", "Portfolio not found.");
            });
        };
        view.addListener(button -> open.run());
        table.setSelectAction(open);
        Panel actions = new Panel(new GridLayout(2));
        controls.forEach(actions::addComponent);
        content.addComponent(actions); content.addComponent(status);
        window.setComponent(content);
        gui.addWindow(window);
        load.run();
        gui.waitForWindowToClose(window);
        return navigation;
    }

    private void details(PortfolioDetails details) {
        BasicWindow window = TuiStyle.page(details.portfolio().name());
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / portfolios / " + details.portfolio().name()));
        Table<String> holdings = new Table<>("Symbol", "Shares", "Last close", "Value");
        holdings.setVisibleRows(10);
        for (PortfolioHolding row : details.holdings()) {
            holdings.getTableModel().addRow(row.symbol(), Integer.toString(row.shares()),
                    money(row.lastClose()), money(row.marketValue()));
        }
        panel.addComponent(holdings.withBorder(Borders.singleLine("Stock holdings")));
        if (details.holdings().isEmpty()) panel.addComponent(new Label("No stocks held."));
        panel.addComponent(new Label("Cash: " + money(details.portfolio().cash())));
        panel.addComponent(new Label("Stocks: " + money(details.stockTotal())));
        panel.addComponent(new Label("Total: " + money(details.portfolio().cash().add(details.stockTotal()))));
        panel.addComponent(new Button("Back", window::close));
        window.setComponent(panel);
        gui.addWindowAndWait(window);
    }

    private static String money(BigDecimal value) {
        return value == null ? "n/a" : "$" + value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
