package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.gui2.table.Table;
import cs.toronto.edu.Analysis.AnalysisService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;
import java.util.Locale;

/** Analysis inputs and tabular results; calculations stay in AnalysisService. */
final class AnalysisScreen {
    private enum Interval {
        WEEK("Week", Period.ofWeeks(1)), MONTH("Month", Period.ofMonths(1)),
        QUARTER("Quarter", Period.ofMonths(3)), YEAR("Year", Period.ofYears(1)),
        FIVE_YEARS("Five years", Period.ofYears(5)), TEN_YEARS("Ten years", Period.ofYears(10));

        private final String label;
        private final Period period;
        Interval(String label, Period period) { this.label = label; this.period = period; }
        @Override public String toString() { return label; }
    }

    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final AnalysisService service;
    private final Clock clock;

    AnalysisScreen(MultiWindowTextGUI gui, UiTasks tasks, AnalysisService service) {
        this(gui, tasks, service, Clock.systemDefaultZone());
    }

    AnalysisScreen(MultiWindowTextGUI gui, UiTasks tasks, AnalysisService service, Clock clock) {
        this.gui = gui; this.tasks = tasks; this.service = service; this.clock = clock;
    }

    void show() {
        BasicWindow window = TuiStyle.page("Analysis");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / analysis"));
        Panel inputs = new Panel(new GridLayout(2));
        TextBox symbol = new TextBox(new TerminalSize(24, 1));
        ComboBox<Interval> interval = new ComboBox<>(Interval.values()).setReadOnly(true);
        inputs.addComponent(new Label("Stock symbol")); inputs.addComponent(symbol);
        inputs.addComponent(new Label("Interval")); inputs.addComponent(interval);
        panel.addComponent(inputs);
        Label context = new Label("Choose a symbol and interval.").setForegroundColor(TuiStyle.BLUE);
        Label range = new Label("");
        Label status = new Label("Tab: move focus | Enter: select | Up/Down: scroll results");
        Table<String> results = new Table<>("Date / timestamp", "Closing price");
        results.setVisibleRows(8);
        results.setCellSelection(false);
        results.setEscapeByArrowKey(false);
        Button history = new Button("Historical prices");
        Button simulate = new Button("Simulate prices");
        Button back = new Button("Back to menu", window::close);
        List<Button> controls = List.of(history, simulate, back);
        java.util.function.Consumer<Boolean> run = simulation -> {
            if (tasks.isBusy()) return;
            String requested = symbol.getText().trim().toUpperCase(Locale.ROOT);
            if (requested.isEmpty()) { status.setText("Enter a stock symbol."); symbol.takeFocus(); return; }
            symbol.setText(requested);
            Interval selected = interval.getSelectedItem();
            LocalDateTime now = LocalDateTime.now(clock);
            if (simulation) {
                var end = now.toLocalDate().plus(selected.period);
                tasks.submit(controls, status, () -> service.simulatePrices(requested, now, end), rows -> {
                    results.getTableModel().clear();
                    for (var row : rows) results.getTableModel().addRow(row.date().toString(),
                            String.format(Locale.ROOT, "%.2f", row.close()));
                    context.setText("Simulated prices: " + requested + " / " + selected);
                    range.setText(now.toLocalDate().plusDays(1) + " to " + end);
                    status.setText(rows.isEmpty() ? "No historical closing prices found for " + requested + "."
                            : rows.size() + " simulated prices. Up/Down: scroll results.");
                });
            } else {
                LocalDateTime from = now.minus(selected.period);
                tasks.submit(controls, status, () -> service.getHistoricalPrices(requested, from, now), rows -> {
                    results.getTableModel().clear();
                    for (var row : rows) results.getTableModel().addRow(row.timestamp().toString(),
                            row.close() == null ? "n/a" : row.close().toString());
                    context.setText("Historical prices: " + requested + " / " + selected);
                    range.setText(from.toLocalDate() + " to " + now.toLocalDate());
                    status.setText(rows.isEmpty() ? "No historical closing prices found in this interval."
                            : rows.size() + " historical prices. Up/Down: scroll results.");
                });
            }
        };
        history.addListener(button -> run.accept(false));
        simulate.addListener(button -> run.accept(true));
        Panel actions = new Panel(new LinearLayout(Direction.HORIZONTAL));
        controls.forEach(actions::addComponent);
        panel.addComponent(actions);
        panel.addComponent(new Label("Simulation: latest 30 historical closes plus random changes."));
        panel.addComponent(context); panel.addComponent(range);
        panel.addComponent(results.withBorder(Borders.singleLine("Analysis results")));
        panel.addComponent(status);
        window.setComponent(panel);
        gui.addWindowAndWait(window);
    }
}
