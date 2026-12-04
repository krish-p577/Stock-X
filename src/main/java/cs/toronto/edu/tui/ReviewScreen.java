package cs.toronto.edu.tui;

import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.gui2.table.*;
import com.googlecode.lanterna.input.KeyStroke;
import cs.toronto.edu.Auth.CurrentUser;
import cs.toronto.edu.Stocklist.ReviewService;
import cs.toronto.edu.Stocklist.ReviewService.Review;
import cs.toronto.edu.Stocklist.StocklistService.StocklistSummary;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Review selection and actions for one captured stocklist identity. */
final class ReviewScreen {
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final ReviewService service;
    private final CurrentUser user;
    private final StocklistSummary list;

    ReviewScreen(MultiWindowTextGUI gui, UiTasks tasks, ReviewService service, CurrentUser user, StocklistSummary list) {
        this.gui = gui; this.tasks = tasks; this.service = service; this.user = user; this.list = list;
    }

    void show() {
        BasicWindow window = TuiStyle.page("Reviews");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocklists / reviews"));
        panel.addComponent(new Label("Stocklist [" + list.id() + "]: " + list.name()));
        panel.addComponent(new Label("Up/Down: choose review | Tab: actions | Enter: read"));
        Label active = new Label("Active review: none").setForegroundColor(TuiStyle.BLUE);
        Label status = new Label("Loading reviews...");
        List<Review> reviews = new ArrayList<>();
        Runnable[] changed = {() -> { }};
        Table<String> table = new Table<>("Reviewer", "Email", "Created", "Edited") {
            @Override public synchronized Table<String> setSelectedRow(int row) {
                super.setSelectedRow(row); changed[0].run(); return this;
            }
            @Override public Interactable.Result handleKeyStroke(KeyStroke key) {
                Interactable.Result result = super.handleKeyStroke(key); changed[0].run(); return result;
            }
        };
        table.setVisibleRows(6); table.setCellSelection(false); table.setEscapeByArrowKey(false);
        table.setTableCellRenderer(new DefaultTableCellRenderer<>() {
            @Override protected void applyStyle(Table<String> owner, String value, int column, int row,
                    boolean selected, TextGUIGraphics graphics) {
                super.applyStyle(owner, value, column, row, selected, graphics);
                if (row == owner.getSelectedRow()) graphics.setForegroundColor(TuiStyle.BLUE).setBackgroundColor(TuiStyle.SELECTION);
            }
        });
        ReviewForms forms = new ReviewForms(gui, tasks, service, list);
        Button read = new Button("Read selected");
        Button write = new Button("Write/edit my review");
        Button deleteOwn = new Button("Delete my review");
        Button moderate = new Button("Remove selected review");
        Button refresh = new Button("Refresh");
        Button back = new Button("Back to stocklists", window::close);
        List<Button> controls = List.of(read, write, deleteOwn, moderate, refresh, back);
        java.util.function.Supplier<Review> selected = () -> {
            int row = table.getSelectedRow(); return row >= 0 && row < reviews.size() ? reviews.get(row) : null;
        };
        java.util.function.Supplier<Review> mine = () -> reviews.stream()
                .filter(review -> review.userId() == user.userId && review.email().equals(user.email)).findFirst().orElse(null);
        changed[0] = () -> {
            Review review = selected.get();
            active.setText(review == null ? "Active review: none" : "Active review: [" + review.userId() + "] "
                    + review.username() + " (" + review.email() + ")");
            if (!tasks.isBusy()) {
                read.setEnabled(review != null); deleteOwn.setEnabled(mine.get() != null);
                moderate.setEnabled(list.owned() && review != null);
            }
        };
        String[] outcome = {null};
        Runnable load = () -> tasks.submit(controls, status, () -> service.getReviews(list.id()), rows -> {
            Review previous = selected.get();
            reviews.clear(); reviews.addAll(rows); table.getTableModel().clear();
            int select = 0;
            for (int i = 0; i < rows.size(); i++) {
                Review row = rows.get(i);
                table.getTableModel().addRow(row.username(), row.email(),
                        row.createdAt() == null ? "n/a" : row.createdAt().toLocalDateTime().toLocalDate().toString(),
                        Objects.equals(row.createdAt(), row.modifiedAt()) ? "no" : "yes");
                if (previous != null && row.userId() == previous.userId() && row.email().equals(previous.email())) select = i;
            }
            if (!rows.isEmpty()) table.setSelectedRow(select);
            changed[0].run();
            status.setText(outcome[0] != null ? outcome[0] : rows.isEmpty() ? "No reviews to show."
                    : "Showing reviews visible to your account.");
            outcome[0] = null;
        }, () -> changed[0].run());
        java.util.function.Consumer<String> completed = message -> {
            if (message != null) { outcome[0] = message; load.run(); }
            changed[0].run();
        };
        Runnable open = () -> { if (!tasks.isBusy() && selected.get() != null) forms.read(selected.get()); };
        read.addListener(button -> open.run()); table.setSelectAction(open);
        write.addListener(button -> { if (!tasks.isBusy()) completed.accept(forms.write(mine.get())); });
        deleteOwn.addListener(button -> { if (!tasks.isBusy() && mine.get() != null) completed.accept(forms.delete(mine.get(), true)); });
        moderate.addListener(button -> {
            if (!tasks.isBusy() && list.owned() && selected.get() != null) completed.accept(forms.delete(selected.get(), false));
        });
        refresh.addListener(button -> load.run());
        panel.addComponent(table.withBorder(Borders.singleLine("Reviews"))); panel.addComponent(active);
        Panel actions = new Panel(new GridLayout(2)); controls.forEach(actions::addComponent);
        panel.addComponent(actions); panel.addComponent(status);
        window.setComponent(panel); gui.addWindow(window); load.run(); gui.waitForWindowToClose(window);
    }
}
