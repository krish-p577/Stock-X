package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.gui2.table.*;
import com.googlecode.lanterna.input.KeyStroke;
import cs.toronto.edu.Friends.FriendsService;
import cs.toronto.edu.Friends.FriendsService.*;
import java.util.ArrayList;
import java.util.List;

/** Friend-request navigation and forms; friendship rules remain in the service. */
final class FriendsScreen {
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final FriendsService service;

    FriendsScreen(MultiWindowTextGUI gui, UiTasks tasks, FriendsService service) {
        this.gui = gui; this.tasks = tasks; this.service = service;
    }

    void show() {
        BasicWindow window = TuiStyle.page("Friends");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / friends / received requests"));
        panel.addComponent(new Label("Up/Down: choose request | Tab: actions"));
        Label active = new Label("Active request: none").setForegroundColor(TuiStyle.BLUE);
        Label status = new Label("Loading received requests...");
        List<FriendRequest> requests = new ArrayList<>();
        Runnable[] selectionChanged = {() -> { }};
        Table<String> table = new Table<>("Username", "Email", "Sent at") {
            @Override public synchronized Table<String> setSelectedRow(int row) {
                super.setSelectedRow(row); selectionChanged[0].run(); return this;
            }
            @Override public Interactable.Result handleKeyStroke(KeyStroke key) {
                Interactable.Result result = super.handleKeyStroke(key);
                selectionChanged[0].run(); return result;
            }
        };
        table.setVisibleRows(7);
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
        Button send = new Button("Send request");
        Button friends = new Button("Current friends");
        Button accept = new Button("Accept request");
        Button decline = new Button("Decline request");
        Button refresh = new Button("Refresh");
        Button back = new Button("Back to menu", window::close);
        List<Button> controls = List.of(send, friends, accept, decline, refresh, back);
        selectionChanged[0] = () -> {
            int row = table.getSelectedRow();
            FriendRequest request = row >= 0 && row < requests.size() ? requests.get(row) : null;
            active.setText(request == null ? "Active request: none" : "Active request: ["
                    + request.requesterId() + "] " + request.username() + " (" + request.requesterEmail() + ")");
            if (!tasks.isBusy()) {
                accept.setEnabled(request != null); decline.setEnabled(request != null);
            }
        };
        String[] outcome = {null};
        Runnable load = () -> tasks.submit(controls, status, service::getReceivedRequests, rows -> {
            int old = table.getSelectedRow();
            FriendRequest previous = old >= 0 && old < requests.size() ? requests.get(old) : null;
            requests.clear(); requests.addAll(rows); table.getTableModel().clear();
            int selection = 0;
            for (int i = 0; i < rows.size(); i++) {
                FriendRequest row = rows.get(i);
                table.getTableModel().addRow(row.username(), row.requesterEmail(),
                        row.sentAt() == null ? "n/a" : row.sentAt().toString());
                if (previous != null && previous.requesterId() == row.requesterId()
                        && previous.requesterEmail().equals(row.requesterEmail())) selection = i;
            }
            if (!rows.isEmpty()) table.setSelectedRow(selection);
            selectionChanged[0].run();
            if (rows.isEmpty()) status.setText("No pending received requests.");
            if (outcome[0] != null) { status.setText(outcome[0]); outcome[0] = null; }
        }, () -> selectionChanged[0].run());
        java.util.function.Consumer<Boolean> respond = accepted -> {
            if (tasks.isBusy()) return;
            int row = table.getSelectedRow();
            if (row < 0 || row >= requests.size()) return;
            FriendRequest request = requests.get(row);
            tasks.submit(controls, status,
                    () -> service.respondToRequest(request.requesterId(), request.requesterEmail(), accepted), result -> {
                        outcome[0] = result.message(); load.run();
                    }, () -> selectionChanged[0].run());
        };
        accept.addListener(button -> respond.accept(true));
        decline.addListener(button -> respond.accept(false));
        refresh.addListener(button -> load.run());
        send.addListener(button -> {
            String message = sendRequest();
            if (message != null) { outcome[0] = message; load.run(); }
        });
        friends.addListener(button -> currentFriends());
        panel.addComponent(table.withBorder(Borders.singleLine("Received requests")));
        panel.addComponent(active);
        Panel actions = new Panel(new GridLayout(2));
        controls.forEach(actions::addComponent);
        panel.addComponent(actions); panel.addComponent(status);
        window.setComponent(panel);
        gui.addWindow(window); load.run(); gui.waitForWindowToClose(window);
    }

    private String sendRequest() {
        BasicWindow window = TuiStyle.page("Send friend request");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / friends / send request"));
        TextBox username = new TextBox(new TerminalSize(28, 1));
        TextBox email = new TextBox(new TerminalSize(28, 1));
        panel.addComponent(new Label("Username")); panel.addComponent(username);
        panel.addComponent(new Label("Email")); panel.addComponent(email);
        Label status = new Label("Tab: move focus | Enter: select");
        Button submit = new Button("Send request");
        Button cancel = new Button("Back", window::close);
        String[] outcome = {null};
        submit.addListener(button -> {
            String name = username.getText().trim();
            String address = email.getText().trim();
            if (name.isEmpty() || address.isEmpty()) { status.setText("Username and email are required."); return; }
            tasks.submit(List.of(submit, cancel), status, () -> service.sendRequest(name, address), result -> {
                if (result.success()) { outcome[0] = result.message(); window.close(); }
                else { status.setText(result.message()); username.takeFocus(); }
            });
        });
        panel.addComponent(submit); panel.addComponent(cancel); panel.addComponent(status);
        window.setComponent(panel); gui.addWindowAndWait(window);
        return outcome[0];
    }

    private void currentFriends() {
        BasicWindow window = TuiStyle.page("Current friends");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / friends / current friends"));
        Table<String> table = new Table<>("Username", "Email");
        table.setVisibleRows(8);
        panel.addComponent(table.withBorder(Borders.singleLine("Current friends")));
        Label status = new Label("Loading friends...");
        Button refresh = new Button("Refresh");
        Button back = new Button("Back", window::close);
        List<Button> controls = List.of(refresh, back);
        Runnable load = () -> tasks.submit(controls, status, service::getFriends, rows -> {
            table.getTableModel().clear();
            for (Friend friend : rows) table.getTableModel().addRow(friend.username(), friend.email());
            if (rows.isEmpty()) status.setText("You have no current friends.");
        });
        refresh.addListener(button -> load.run());
        panel.addComponent(refresh); panel.addComponent(back); panel.addComponent(status);
        window.setComponent(panel); gui.addWindow(window); load.run(); gui.waitForWindowToClose(window);
    }
}
