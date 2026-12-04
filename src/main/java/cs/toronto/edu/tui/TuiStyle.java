package cs.toronto.edu.tui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.TerminalPosition;
import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.TerminalTextUtils;
import com.googlecode.lanterna.graphics.SimpleTheme;
import com.googlecode.lanterna.gui2.*;
import java.util.List;

/** Shared palette and plain, top-left pages for the terminal interface. */
final class TuiStyle {
    static final TextColor BACKGROUND = TextColor.Factory.fromString("#1a1b26");
    static final TextColor FOREGROUND = TextColor.Factory.fromString("#a9b1d6");
    static final TextColor BLUE = TextColor.Factory.fromString("#7aa2f7");
    static final TextColor PURPLE = TextColor.Factory.fromString("#bb9af7");
    static final TextColor SELECTION = TextColor.Factory.fromString("#292e42");

    private TuiStyle() { }

    static SimpleTheme theme() {
        SimpleTheme theme = SimpleTheme.makeTheme(false, FOREGROUND, BACKGROUND,
                BLUE, SELECTION, PURPLE, BACKGROUND, BACKGROUND);
        theme.getDefinition(Button.class).setRenderer(Button.class, type -> new SlashButtonRenderer());
        return theme;
    }

    static SimpleTheme theme(String username) {
        SimpleTheme theme = theme();
        String signedIn = " Signed in: " + username.replaceAll("\\p{Cntrl}", " ") + " ";
        theme.setWindowPostRenderer((graphics, gui, window) -> {
            int width = Math.min(window.getSize().getColumns(),
                    graphics.getSize().getColumns() - window.getPosition().getColumn());
            if (width < 5) return;
            String label = TerminalTextUtils.fitString(signedIn, Math.min(width - 4,
                    TerminalTextUtils.getColumnWidth(signedIn)));
            graphics.setForegroundColor(BLUE);
            graphics.setBackgroundColor(BACKGROUND);
            graphics.putString(window.getPosition().getColumn() + width
                    - TerminalTextUtils.getColumnWidth(label) - 2,
                    window.getPosition().getRow(), label);
        });
        return theme;
    }

    static BasicWindow page(String title) {
        BasicWindow window = new BasicWindow(title) {
            @Override public void setComponent(Component component) {
                super.setComponent(component.withBorder(Borders.singleLine()));
            }
        };
        window.setHints(List.of(Window.Hint.FULL_SCREEN, Window.Hint.NO_DECORATIONS));
        return window;
    }

    private static final class SlashButtonRenderer extends Button.DefaultButtonRenderer {
        @Override public TerminalSize getPreferredSize(Button button) {
            return new TerminalSize(TerminalTextUtils.getColumnWidth(button.getLabel()) + 6, 1);
        }

        @Override public TerminalPosition getCursorLocation(Button button) {
            return new TerminalPosition(3, 0);
        }

        @Override public void drawComponent(TextGUIGraphics graphics, Button button) {
            var definition = button.getThemeDefinition();
            graphics.applyThemeStyle(!button.isEnabled() ? definition.getInsensitive()
                    : button.isFocused() ? definition.getSelected() : definition.getNormal());
            graphics.fill(' ');
            graphics.putString(0, 0, "// " + button.getLabel() + " \\\\");
        }
    }

    static Label heading(String title) {
        return new Label(title).setForegroundColor(PURPLE);
    }

    static void message(MultiWindowTextGUI gui, String title, String text) {
        BasicWindow window = page(title);
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(heading("stock-x / " + title));
        panel.addComponent(new EmptySpace());
        panel.addComponent(new Label(text));
        panel.addComponent(new EmptySpace());
        panel.addComponent(new Button("Back", window::close));
        window.setComponent(panel);
        gui.addWindowAndWait(window);
    }
}
