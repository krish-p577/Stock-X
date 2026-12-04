package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import cs.toronto.edu.Stocklist.StocklistService;
import cs.toronto.edu.Stocklist.StocklistService.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Collects stocklist input; permissions and mutations remain in the service. */
final class StocklistForms {
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final StocklistService service;

    StocklistForms(MultiWindowTextGUI gui, UiTasks tasks, StocklistService service) {
        this.gui = gui; this.tasks = tasks; this.service = service;
    }

    String create() {
        return form("Create stocklist", null, List.of("Name"), values -> {
            String name = required(values.get(0), "Enter a stocklist name.");
            return () -> new OperationResult(true, "Created stock list " + service.createStocklist(name) + ".");
        });
    }

    String stock(StocklistSummary list, boolean add) {
        return form(add ? "Add stock" : "Remove stock", list,
                add ? List.of("Stock symbol", "Shares") : List.of("Stock symbol"), values -> {
            String symbol = required(values.get(0), "Enter a stock symbol.").toUpperCase(Locale.ROOT);
            if (!add) return () -> service.removeStock(list.id(), symbol);
            int shares;
            try { shares = Integer.parseInt(values.get(1).trim()); }
            catch (NumberFormatException e) { throw new IllegalArgumentException("Enter a whole number of shares."); }
            return () -> service.addStock(list.id(), symbol, shares);
        });
    }

    String share(StocklistSummary list, boolean share) {
        return form(share ? "Share with friend" : "Stop sharing", list, List.of("Friend's username"), values -> {
            String friend = required(values.get(0), "Enter a friend's username.");
            return () -> share ? service.shareWithFriend(list.id(), friend) : service.unshare(list.id(), friend);
        });
    }

    String visibility(StocklistSummary list, boolean makePublic) {
        return form(makePublic ? "Make public" : "Make non-public", list, List.of(),
                values -> () -> service.setPublic(list.id(), makePublic));
    }

    String delete(StocklistSummary list) {
        return form("Delete stocklist", list, List.of(), values -> () -> service.deleteStocklist(list.id()));
    }

    private static String required(String value, String message) {
        String result = value.trim();
        if (result.isEmpty()) throw new IllegalArgumentException(message);
        return result;
    }

    @FunctionalInterface
    private interface Prepare { UiTasks.Work<OperationResult> prepare(List<String> values); }

    private String form(String title, StocklistSummary list, List<String> labels, Prepare prepare) {
        BasicWindow window = TuiStyle.page(title);
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocklists / " + title));
        if (list != null) panel.addComponent(new Label("Stocklist [" + list.id() + "]: " + list.name()));
        boolean delete = title.equals("Delete stocklist");
        if (delete) panel.addComponent(new Label("Delete this stocklist, its stocks, sharing permissions and reviews?"));
        else if (labels.isEmpty()) panel.addComponent(new Label(title.equals("Make non-public")
                ? "Hide this list from the public. Existing sharing remains."
                : "Allow everyone to view this list?"));
        List<TextBox> fields = new ArrayList<>();
        for (String label : labels) {
            panel.addComponent(new Label(label));
            TextBox field = new TextBox(new TerminalSize(28, 1));
            fields.add(field); panel.addComponent(field);
        }
        Label status = new Label("Tab: move focus | Enter: select");
        Button submit = new Button(delete ? "Confirm delete" : title);
        Button cancel = new Button(delete ? "Cancel" : "Back", window::close);
        String[] outcome = {null};
        submit.addListener(button -> {
            try {
                UiTasks.Work<OperationResult> work = prepare.prepare(fields.stream().map(TextBox::getText).toList());
                tasks.submit(List.of(submit, cancel), status, work, result -> {
                    if (result.success()) { outcome[0] = result.message(); window.close(); }
                    else {
                        status.setText(result.message());
                        if (!fields.isEmpty()) fields.get(0).takeFocus();
                        else cancel.takeFocus();
                    }
                });
            } catch (IllegalArgumentException error) { status.setText(error.getMessage()); }
        });
        Panel actions = new Panel(new LinearLayout(Direction.HORIZONTAL));
        // Deletion defaults to Cancel so an accidental Enter cannot remove a list.
        if (delete) { actions.addComponent(cancel); actions.addComponent(submit); }
        else { actions.addComponent(submit); actions.addComponent(cancel); }
        panel.addComponent(actions); panel.addComponent(status);
        window.setComponent(panel);
        gui.addWindowAndWait(window);
        return outcome[0];
    }
}
