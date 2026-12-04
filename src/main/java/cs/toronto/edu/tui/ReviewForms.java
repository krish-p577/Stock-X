package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import cs.toronto.edu.Stocklist.ReviewService;
import cs.toronto.edu.Stocklist.ReviewService.*;
import cs.toronto.edu.Stocklist.StocklistService.StocklistSummary;
import java.util.List;
import java.util.Objects;

/** Review text and confirmations; access rules and database changes stay in the service. */
final class ReviewForms {
    /** Own-review cleanup remains available after access to a list is revoked. */
    static String deleteOwnById(MultiWindowTextGUI gui, UiTasks tasks, ReviewService service) {
        BasicWindow window = TuiStyle.page("Delete my review by ID");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocklists / delete my review"));
        panel.addComponent(new Label("Use this for a stocklist you can no longer view."));
        panel.addComponent(new Label("Stocklist ID"));
        TextBox id = new TextBox(new TerminalSize(20, 1));
        panel.addComponent(id);
        Label status = new Label("Only the review owned by your account will be removed.");
        String[] outcome = {null};
        Button next = new Button("Continue", () -> {
            int stocklistId;
            try {
                stocklistId = Integer.parseInt(id.getText().trim());
                if (stocklistId <= 0) throw new NumberFormatException();
            } catch (NumberFormatException error) {
                status.setText("Enter a positive stocklist ID."); id.takeFocus(); return;
            }
            String result = confirmOwnById(gui, tasks, service, stocklistId);
            if (result != null) { outcome[0] = result; window.close(); }
        });
        panel.addComponent(next);
        panel.addComponent(new Button("Back", window::close));
        panel.addComponent(status);
        window.setComponent(panel); gui.addWindowAndWait(window);
        return outcome[0];
    }

    private static String confirmOwnById(MultiWindowTextGUI gui, UiTasks tasks,
            ReviewService service, int stocklistId) {
        BasicWindow window = TuiStyle.page("Delete review");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocklists / delete my review"));
        panel.addComponent(new Label("Delete your review on stocklist [" + stocklistId + "]?"));
        Label status = new Label("Only your review is removed, not the stocklist.");
        String[] outcome = {null};
        Button cancel = new Button("Cancel", window::close);
        Button confirm = new Button("Confirm delete");
        confirm.addListener(button -> tasks.submit(List.of(cancel, confirm), status,
                () -> service.deleteMyReview(stocklistId), result -> {
                    if (result.success()) { outcome[0] = result.message(); window.close(); }
                    else { status.setText(result.message()); cancel.takeFocus(); }
                }));
        Panel actions = new Panel(new LinearLayout(Direction.HORIZONTAL));
        actions.addComponent(cancel); actions.addComponent(confirm);
        panel.addComponent(actions); panel.addComponent(status);
        window.setComponent(panel); gui.addWindowAndWait(window);
        return outcome[0];
    }

    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final ReviewService service;
    private final StocklistSummary list;

    ReviewForms(MultiWindowTextGUI gui, UiTasks tasks, ReviewService service, StocklistSummary list) {
        this.gui = gui; this.tasks = tasks; this.service = service; this.list = list;
    }

    void read(Review review) {
        BasicWindow window = TuiStyle.page("Read review");
        Panel panel = base("Read review");
        panel.addComponent(new Label(author(review)));
        panel.addComponent(new Label("Created: " + date(review.createdAt())));
        if (!Objects.equals(review.createdAt(), review.modifiedAt()))
            panel.addComponent(new Label("Edited: " + date(review.modifiedAt())));
        TextBox text = new TextBox(new TerminalSize(62, 8), review.content(), TextBox.Style.MULTI_LINE)
                .setReadOnly(true);
        // Read-only navigation uses the full viewport height. A horizontal
        // scrollbar otherwise hides the last line of long multiline reviews.
        TextBox.DefaultTextBoxRenderer readerRenderer = new TextBox.DefaultTextBoxRenderer();
        readerRenderer.setHideScrollBars(true);
        text.setRenderer(readerRenderer);
        panel.addComponent(text.withBorder(Borders.singleLine("Review")));
        panel.addComponent(new Label("Arrow keys: scroll text | Tab: Back"));
        panel.addComponent(new Button("Back", window::close));
        window.setComponent(panel); gui.addWindowAndWait(window);
    }

    String write(Review own) {
        BasicWindow window = TuiStyle.page("Write or edit my review");
        Panel panel = base("Write or edit my review");
        panel.addComponent(new Label("Your review (maximum 4000 characters). Enter: new line | Tab: actions"));
        TextBox text = new TextBox(new TerminalSize(62, 8), own == null ? "" : own.content(), TextBox.Style.MULTI_LINE);
        panel.addComponent(text.withBorder(Borders.singleLine("Review text")));
        Label status = new Label("Save posts a new review or updates your existing review.");
        Button save = new Button("Save review");
        Button back = new Button("Back", window::close);
        String[] outcome = {null};
        save.addListener(button -> {
            String content = text.getText();
            if (content.isBlank()) { status.setText("Review cannot be empty."); text.takeFocus(); return; }
            if (content.length() > 4000) { status.setText("Review must be 4000 characters or less."); text.takeFocus(); return; }
            tasks.submit(List.of(save, back), status, () -> service.writeReview(list.id(), content), result -> {
                if (result.success()) { outcome[0] = result.message(); window.close(); }
                else { status.setText(result.message()); text.takeFocus(); }
            });
        });
        Panel actions = new Panel(new LinearLayout(Direction.HORIZONTAL));
        actions.addComponent(save); actions.addComponent(back);
        panel.addComponent(actions); panel.addComponent(status);
        window.setComponent(panel); gui.addWindowAndWait(window);
        return outcome[0];
    }

    String delete(Review review, boolean own) {
        BasicWindow window = TuiStyle.page("Delete review");
        Panel panel = base("Delete review");
        panel.addComponent(new Label("Delete the review by " + author(review) + "?"));
        Label status = new Label("This removes the selected review.");
        Button cancel = new Button("Cancel", window::close);
        Button confirm = new Button("Confirm delete");
        String[] outcome = {null};
        confirm.addListener(button -> tasks.submit(List.of(cancel, confirm), status,
                () -> own ? service.deleteMyReview(list.id())
                        : service.deleteReviewOnMyList(list.id(), review.userId(), review.email()), result -> {
                    if (result.success()) { outcome[0] = result.message(); window.close(); }
                    else { status.setText(result.message()); cancel.takeFocus(); }
                }));
        Panel actions = new Panel(new LinearLayout(Direction.HORIZONTAL));
        actions.addComponent(cancel); actions.addComponent(confirm);
        panel.addComponent(actions); panel.addComponent(status);
        window.setComponent(panel); gui.addWindowAndWait(window);
        return outcome[0];
    }

    private Panel base(String action) {
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / stocklists / reviews / " + action));
        panel.addComponent(new Label("Stocklist [" + list.id() + "]: " + list.name()));
        return panel;
    }

    private static String author(Review review) {
        return review.username() + " [" + review.userId() + "] (" + review.email() + ")";
    }

    private static String date(java.sql.Timestamp timestamp) { return timestamp == null ? "n/a" : timestamp.toString(); }
}
