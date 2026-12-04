package cs.toronto.edu.tui;

import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.gui2.table.*;
import com.googlecode.lanterna.input.KeyStroke;
import cs.toronto.edu.Stocklist.StocklistService;
import cs.toronto.edu.Stocklist.ReviewService;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Stocklist.StocklistService.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Accessible stocklists and owner actions, separate from database operations. */
final class StocklistScreen {
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final StocklistService service;
    private final ReviewService reviews;
    private final CurrentUser user;

    StocklistScreen(MultiWindowTextGUI gui, UiTasks tasks, StocklistService service,
            ReviewService reviews, CurrentUser user) {
        this.gui = gui; this.tasks = tasks; this.service = service;
        this.reviews = reviews; this.user = user;
    }

    void show() {
        BasicWindow window = TuiStyle.page("Stocklists");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocklists"));
        panel.addComponent(new Label("Up/Down: choose stocklist | Tab: actions | Enter: view"));
        Label active = new Label("Active stocklist: none").setForegroundColor(TuiStyle.BLUE);
        Label status = new Label("Loading stocklists...");
        List<StocklistSummary> lists = new ArrayList<>();
        List<Button> ownerActions = new ArrayList<>();
        Runnable[] selectionChanged = {() -> { }};
        Table<String> table = new Table<>("ID", "Stocklist", "Owner", "Visibility") {
            @Override public synchronized Table<String> setSelectedRow(int row) {
                super.setSelectedRow(row); selectionChanged[0].run(); return this;
            }
            @Override public Interactable.Result handleKeyStroke(KeyStroke key) {
                Interactable.Result result = super.handleKeyStroke(key);
                selectionChanged[0].run(); return result;
            }
        };
        table.setVisibleRows(5);
        table.setCellSelection(false);
        table.setEscapeByArrowKey(false);
        table.setTableCellRenderer(new DefaultTableCellRenderer<>() {
            @Override protected void applyStyle(Table<String> owner, String value, int column,
                    int row, boolean selected, TextGUIGraphics graphics) {
                super.applyStyle(owner, value, column, row, selected, graphics);
                if (row == owner.getSelectedRow()) graphics.setForegroundColor(TuiStyle.BLUE)
                        .setBackgroundColor(TuiStyle.SELECTION);
            }
        });
        Button create = new Button("Create stocklist");
        Button view = new Button("View selected");
        Button refresh = new Button("Refresh");
        Button back = new Button("Back to menu", window::close);
        StocklistForms forms = new StocklistForms(gui, tasks, service);
        Button add = new Button("Add stock");
        Button remove = new Button("Remove stock");
        Button makePublic = new Button("Make public");
        Button makePrivate = new Button("Make non-public");
        Button share = new Button("Share with friend");
        Button unshare = new Button("Stop sharing");
        Button delete = new Button("Delete stocklist");
        Button review = new Button("Reviews");
        Button deleteOwnById = new Button("Delete my review by ID");
        ownerActions.addAll(List.of(add, remove, makePublic, makePrivate, share, unshare, delete));
        List<Button> controls = List.of(create, view, add, remove, makePublic, makePrivate,
                share, unshare, delete, refresh, review, deleteOwnById, back);
        selectionChanged[0] = () -> {
            int row = table.getSelectedRow();
            StocklistSummary selected = row >= 0 && row < lists.size() ? lists.get(row) : null;
            active.setText(selected == null ? "Active stocklist: none" : "Active stocklist: ["
                    + selected.id() + "] " + selected.name() + (selected.owned() ? " (owner)" : " (view only)"));
            if (!tasks.isBusy()) {
                ownerActions.forEach(button -> button.setEnabled(selected != null && selected.owned()));
                view.setEnabled(selected != null);
                review.setEnabled(selected != null);
            }
        };
        String[] outcome = {null};
        Runnable load = () -> tasks.submit(controls, status, service::getAccessibleStocklists, rows -> {
            int previous = table.getSelectedRow();
            Integer id = previous >= 0 && previous < lists.size() ? lists.get(previous).id() : null;
            lists.clear(); lists.addAll(rows); table.getTableModel().clear();
            int rowToSelect = 0;
            for (int i = 0; i < rows.size(); i++) {
                StocklistSummary row = rows.get(i);
                table.getTableModel().addRow(Integer.toString(row.id()), row.name(), row.owner(), row.visibility());
                if (id != null && row.id() == id) rowToSelect = i;
            }
            if (!rows.isEmpty()) table.setSelectedRow(rowToSelect);
            selectionChanged[0].run();
            if (rows.isEmpty()) status.setText("No accessible stocklists. Choose Create stocklist.");
            if (outcome[0] != null) { status.setText(outcome[0]); outcome[0] = null; }
        }, () -> selectionChanged[0].run());
        java.util.function.Consumer<String> completed = message -> {
            if (message != null) { outcome[0] = message; load.run(); }
        };
        java.util.function.Consumer<Function<StocklistSummary, String>> edit = action -> {
            if (tasks.isBusy()) return;
            int row = table.getSelectedRow();
            if (row < 0 || row >= lists.size() || !lists.get(row).owned()) {
                status.setText("Only the owner can change this stocklist."); return;
            }
            completed.accept(action.apply(lists.get(row)));
            selectionChanged[0].run();
        };
        create.addListener(button -> completed.accept(forms.create()));
        add.addListener(button -> edit.accept(list -> forms.stock(list, true)));
        remove.addListener(button -> edit.accept(list -> forms.stock(list, false)));
        makePublic.addListener(button -> edit.accept(list -> forms.visibility(list, true)));
        makePrivate.addListener(button -> edit.accept(list -> forms.visibility(list, false)));
        share.addListener(button -> edit.accept(list -> forms.share(list, true)));
        unshare.addListener(button -> edit.accept(list -> forms.share(list, false)));
        delete.addListener(button -> edit.accept(forms::delete));
        review.addListener(button -> {
            int row = table.getSelectedRow();
            if (tasks.isBusy() || row < 0 || row >= lists.size()) return;
            new ReviewScreen(gui, tasks, reviews, user, lists.get(row)).show();
            selectionChanged[0].run();
        });
        deleteOwnById.addListener(button -> {
            if (!tasks.isBusy()) completed.accept(ReviewForms.deleteOwnById(gui, tasks, reviews));
            selectionChanged[0].run();
        });
        refresh.addListener(button -> load.run());
        Runnable open = () -> {
            int row = table.getSelectedRow();
            if (row < 0 || row >= lists.size() || tasks.isBusy()) return;
            int id = lists.get(row).id();
            tasks.submit(controls, status, () -> service.getStocklist(id), result -> {
                selectionChanged[0].run();
                if (result.isPresent()) details(result.get());
                else TuiStyle.message(gui, "Unavailable", "Stock list not found.");
            }, () -> selectionChanged[0].run());
        };
        view.addListener(button -> open.run()); table.setSelectAction(open);
        panel.addComponent(table.withBorder(Borders.singleLine("Accessible stocklists")));
        panel.addComponent(active);
        Panel actions = new Panel(new GridLayout(2));
        controls.forEach(actions::addComponent);
        panel.addComponent(actions); panel.addComponent(status);
        window.setComponent(panel);
        gui.addWindow(window); load.run(); gui.waitForWindowToClose(window);
    }

    private void details(StocklistDetails details) {
        BasicWindow window = TuiStyle.page("Stocklist " + details.id());
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocklists / " + details.name()));
        Table<String> holdings = new Table<>("Symbol", "Shares", "Last close", "Value");
        holdings.setVisibleRows(8);
        for (StocklistHolding row : details.holdings()) holdings.getTableModel().addRow(row.symbol(),
                Integer.toString(row.shares()), money(row.lastClose()), money(row.marketValue()));
        panel.addComponent(holdings.withBorder(Borders.singleLine("Stock holdings")));
        if (details.holdings().isEmpty()) panel.addComponent(new Label("No stocks in this list."));
        panel.addComponent(new Label("Total value: " + money(details.total())));
        panel.addComponent(new Button("Back", window::close));
        window.setComponent(panel); gui.addWindowAndWait(window);
    }

    private static String money(Double value) {
        return value == null ? "n/a" : String.format(Locale.ROOT, "$%.2f", value);
    }
}
