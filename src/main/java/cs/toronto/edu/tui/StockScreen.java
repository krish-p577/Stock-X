package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.gui2.table.Table;
import cs.toronto.edu.Stock.StockService;
import cs.toronto.edu.Stock.StockService.StockQuote;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Stock forms and rendering; stock queries and validation remain in StockService. */
final class StockScreen {
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final StockService service;

    StockScreen(MultiWindowTextGUI gui, UiTasks tasks, StockService service) {
        this.gui = gui;
        this.tasks = tasks;
        this.service = service;
    }

    void show() {
        BasicWindow window = TuiStyle.page("Stocks");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocks"));
        panel.addComponent(new Label("Stock symbol (e.g. AAPL)"));
        TextBox symbol = new TextBox(new TerminalSize(24, 1));
        panel.addComponent(symbol);
        Label active = new Label("Stock: none").setForegroundColor(TuiStyle.BLUE);
        Table<String> quote = new Table<>("Field", "Value");
        quote.setVisibleRows(7);
        Label status = new Label("Enter a symbol, then choose View latest.");
        Button lookup = new Button("View latest");
        Button record = new Button("Record daily data");
        Button back = new Button("Back", window::close);
        List<Button> controls = List.of(lookup, record, back);
        java.util.function.BiConsumer<String, String> load = (requested, message) -> {
            if (requested.isEmpty()) { status.setText("Enter a stock symbol."); symbol.takeFocus(); return; }
            tasks.submit(controls, status, () -> service.getLatestStock(requested), result -> {
                quote.getTableModel().clear();
                active.setText("Stock: " + requested);
                result.ifPresent(value -> fillQuote(quote, value));
                status.setText(result.isEmpty() ? "No daily data found for " + requested + "."
                        : message == null ? "Latest available daily data." : message);
            });
        };
        lookup.addListener(button -> {
            String requested = normalize(symbol.getText());
            symbol.setText(requested);
            load.accept(requested, null);
        });
        record.addListener(button -> {
            Recorded result = record(normalize(symbol.getText()));
            if (result != null) {
                symbol.setText(result.symbol());
                load.accept(result.symbol(), result.message());
            }
        });
        Panel actions = new Panel(new LinearLayout(Direction.HORIZONTAL));
        controls.forEach(actions::addComponent);
        panel.addComponent(actions);
        panel.addComponent(active);
        panel.addComponent(quote.withBorder(Borders.singleLine("Latest daily data")));
        panel.addComponent(status);
        window.setComponent(panel);
        gui.addWindowAndWait(window);
    }

    private static void fillQuote(Table<String> table, StockQuote quote) {
        var model = table.getTableModel();
        model.addRow("Timestamp", quote.timestamp().toString());
        model.addRow("Open", Double.toString(quote.open()));
        model.addRow("High", Double.toString(quote.high()));
        model.addRow("Low", Double.toString(quote.low()));
        model.addRow("Close", Double.toString(quote.close()));
        model.addRow("Volume", Long.toString(quote.volume()));
    }

    private record Recorded(String symbol, String message) { }

    private Recorded record(String initialSymbol) {
        BasicWindow window = TuiStyle.page("Record daily stock data");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocks / record daily data"));
        Panel inputs = new Panel(new GridLayout(2));
        List<TextBox> fields = new ArrayList<>();
        for (String label : List.of("Symbol", "Date (YYYY-MM-DD)", "Open", "High", "Low", "Close", "Volume")) {
            inputs.addComponent(new Label(label));
            TextBox field = new TextBox(new TerminalSize(24, 1));
            fields.add(field);
            inputs.addComponent(field);
        }
        fields.get(0).setText(initialSymbol);
        panel.addComponent(inputs);
        Label status = new Label("Tab: move focus | Enter: select");
        Button submit = new Button("Record data");
        Button cancel = new Button("Back", window::close);
        Recorded[] outcome = {null};
        submit.addListener(button -> {
            try {
                String symbol = normalize(fields.get(0).getText());
                if (symbol.isEmpty()) throw new IllegalArgumentException("Enter a stock symbol.");
                LocalDate date;
                try { date = LocalDate.parse(fields.get(1).getText().trim()); }
                catch (DateTimeParseException e) { throw new IllegalArgumentException("Use a date like 2026-12-03."); }
                double open = price(fields.get(2).getText());
                double high = price(fields.get(3).getText());
                double low = price(fields.get(4).getText());
                double close = price(fields.get(5).getText());
                long volume;
                try { volume = Long.parseLong(fields.get(6).getText().trim()); }
                catch (NumberFormatException e) { throw new IllegalArgumentException("Volume must be a whole number."); }
                tasks.submit(List.of(submit, cancel), status,
                        () -> service.addDailyData(symbol, date, open, high, low, close, volume), result -> {
                            if (result.success()) {
                                outcome[0] = new Recorded(symbol, result.message());
                                window.close();
                            } else {
                                status.setText(result.message());
                                fields.get(0).takeFocus();
                            }
                        });
            } catch (IllegalArgumentException e) { status.setText(e.getMessage()); }
        });
        Panel actions = new Panel(new LinearLayout(Direction.HORIZONTAL));
        actions.addComponent(submit); actions.addComponent(cancel);
        panel.addComponent(actions); panel.addComponent(status);
        window.setComponent(panel);
        gui.addWindowAndWait(window);
        return outcome[0];
    }

    private static double price(String text) {
        try {
            double value = Double.parseDouble(text.trim());
            if (!Double.isFinite(value)) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException e) { throw new IllegalArgumentException("Prices must be finite numbers like 155.20."); }
    }

    private static String normalize(String symbol) { return symbol.trim().toUpperCase(Locale.ROOT); }
}
