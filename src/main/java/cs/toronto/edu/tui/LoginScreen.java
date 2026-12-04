package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;

import cs.toronto.edu.Auth.AuthService;
import cs.toronto.edu.Auth.CurrentUser;

import java.util.List;

final class LoginScreen {
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final AuthService auth;
    private CurrentUser user;

    LoginScreen(MultiWindowTextGUI gui, UiTasks tasks, AuthService auth) {
        this.gui = gui;
        this.tasks = tasks;
        this.auth = auth;
    }

    CurrentUser show() {
        BasicWindow window = TuiStyle.page("STOCK-X / Welcome");
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / Sign in"));
        panel.addComponent(new EmptySpace(new TerminalSize(1, 1)));
        TextBox username = new TextBox(new TerminalSize(28, 1));
        TextBox password = new TextBox(new TerminalSize(28, 1)).setMask('*');
        panel.addComponent(new Label("Username"));
        panel.addComponent(username);
        panel.addComponent(new Label("Password"));
        panel.addComponent(password);
        Label status = new Label("Tab: move focus | Enter: select");
        Button login = new Button("Log in");
        Button register = new Button("Create account", this::register);
        Button quit = new Button("Quit", window::close);
        List<Button> controls = List.of(login, register, quit);
        login.addListener(button -> {
            String name = username.getText().trim();
            String secret = password.getText().trim();
            if (name.isEmpty() || secret.isEmpty()) {
                status.setText("Enter your username and password.");
                return;
            }
            tasks.submit(controls, status, () -> auth.authenticate(name, secret), result -> {
                password.setText("");
                if (result.isPresent()) {
                    user = result.get();
                    window.close();
                } else status.setText("Username or password incorrect.");
            });
        });
        Panel actions = new Panel(new LinearLayout(Direction.HORIZONTAL));
        controls.forEach(actions::addComponent);
        panel.addComponent(actions);
        panel.addComponent(status);
        window.setComponent(panel);
        gui.addWindowAndWait(window);
        return user;
    }

    private void register() {
        BasicWindow window = TuiStyle.page("Create account");
        Panel form = new Panel(new LinearLayout(Direction.VERTICAL));
        form.addComponent(TuiStyle.heading("stock-x / Create account"));
        form.addComponent(new EmptySpace());
        TextBox username = new TextBox(new TerminalSize(28, 1));
        TextBox email = new TextBox(new TerminalSize(28, 1));
        TextBox password = new TextBox(new TerminalSize(28, 1)).setMask('*');
        form.addComponent(new Label("Username")); form.addComponent(username);
        form.addComponent(new Label("Email")); form.addComponent(email);
        form.addComponent(new Label("Password")); form.addComponent(password);
        Label status = new Label("Tab: move focus | Enter: select");
        Button create = new Button("Create account");
        Button cancel = new Button("Back", window::close);
        create.addListener(button -> {
            String name = username.getText().trim();
            String address = email.getText().trim();
            String secret = password.getText().trim();
            if (name.isEmpty() || address.isEmpty() || secret.isEmpty()) {
                status.setText("Complete all three fields."); return;
            }
            tasks.submit(List.of(create, cancel), status, () -> auth.register(name, address, secret), created -> {
                password.setText("");
                if (created) {
                    window.close();
                    TuiStyle.message(gui, "Account created", "You can now log in.");
                } else status.setText("Account already exists.");
            });
        });
        form.addComponent(create); form.addComponent(cancel); form.addComponent(status);
        window.setComponent(form);
        gui.addWindowAndWait(window);
    }
}
