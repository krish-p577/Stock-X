package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import junit.framework.TestCase;

public class SessionHeaderTest extends TestCase {
    public void testHeaderFollowsSessionAndFitsAfterResize() throws Exception {
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            MultiWindowTextGUI gui = new MultiWindowTextGUI(screen);
            BasicWindow window = TuiStyle.page("Stocks");
            window.setComponent(new Label("stock-x / stocks"));
            gui.setTheme(TuiStyle.theme("alice"));
            gui.addWindow(window);
            gui.updateScreen();
            assertTrue(topRow(terminal).contains("Signed in: alice"));
            terminal.setTerminalSize(new TerminalSize(24, 15));
            screen.doResizeIfNecessary();
            gui.updateScreen();
            assertTrue(topRow(terminal).contains("Signed in: alice"));
            window.close();
            gui.setTheme(TuiStyle.theme());
            BasicWindow login = TuiStyle.page("Sign in");
            login.setComponent(new Label("Sign in"));
            gui.addWindow(login);
            gui.updateScreen();
            assertFalse(topRow(terminal).contains("alice"));
            gui.setTheme(TuiStyle.theme("bob"));
            gui.updateScreen();
            assertTrue(topRow(terminal).contains("Signed in: bob"));
            login.close();
        }
    }

    private static String topRow(DefaultVirtualTerminal terminal) {
        StringBuilder row = new StringBuilder();
        for (int x = 0; x < terminal.getTerminalSize().getColumns(); x++) {
            row.append(terminal.getCharacter(x, 0).getCharacterString());
        }
        return row.toString();
    }
}
