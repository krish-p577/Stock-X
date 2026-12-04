package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.input.*;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Stock.StockService;
import cs.toronto.edu.Stock.StockService.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import junit.framework.TestCase;

public class StockScreenTest extends TestCase {
    public void testLookupNormalizesSymbolAndClearsMissingQuote() throws Exception {
        Thread ui = Thread.currentThread();
        StockService service = new StockService(null) {
            @Override public Optional<StockQuote> getLatestStock(String symbol) {
                assertNotSame(ui, Thread.currentThread());
                return symbol.equals("AAPL") ? Optional.of(quote(symbol)) : Optional.empty();
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            TestGui gui = new TestGui(screen, terminal) {
                @Override void interact(Window window) throws Exception {
                    TextBox input = components(window.getComponent(), TextBox.class).get(0);
                    input.setText(" aapl ");
                    press(window, "View latest");
                    pump(() -> text().contains("Latest available daily data."));
                    assertEquals("AAPL", input.getText());
                    assertTrue(text().contains("42.25"));
                    input.setText("missing");
                    press(window, "View latest");
                    pump(() -> text().contains("No daily data found for MISSING."));
                    assertFalse("Previous stock data is removed", text().contains("42.25"));
                    press(window, "Back");
                }
            };
            try (UiTasks tasks = new UiTasks(gui)) { new StockScreen(gui, tasks, service).show(); }
        }
    }

    public void testRecordRejectsInvalidInputThenRetriesAndRefreshes() throws Exception {
        AtomicInteger writes = new AtomicInteger();
        AtomicInteger reads = new AtomicInteger();
        Thread ui = Thread.currentThread();
        StockService service = new StockService(null) {
            @Override public OperationResult addDailyData(String symbol, LocalDate date, double open,
                    double high, double low, double close, long volume) {
                assertNotSame(ui, Thread.currentThread());
                assertEquals("AAPL", symbol);
                assertEquals(LocalDate.of(2026, 12, 3), date);
                assertEquals(100L, volume);
                return writes.incrementAndGet() == 1 ? new OperationResult(false, "Duplicate day.")
                        : new OperationResult(true, "Recorded AAPL.");
            }
            @Override public Optional<StockQuote> getLatestStock(String symbol) {
                reads.incrementAndGet();
                return Optional.of(quote(symbol));
            }
        };
        DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            screen.startScreen();
            TestGui gui = new TestGui(screen, terminal) {
                @Override void interact(Window window) throws Exception {
                    if (window.getTitle().equals("Stocks")) {
                        press(window, "Record daily data");
                        pump(() -> reads.get() == 1 && text().contains("Recorded AAPL."));
                        assertTrue(text().contains("42.25"));
                        press(window, "Back");
                        return;
                    }
                    List<TextBox> fields = components(window.getComponent(), TextBox.class);
                    String[] values = {" aapl ", "2026-12-03", "NaN", "44", "40", "42", "100"};
                    for (int i = 0; i < values.length; i++) fields.get(i).setText(values[i]);
                    press(window, "Record data");
                    updateScreen();
                    assertTrue(text().contains("Prices must be finite numbers"));
                    assertEquals(0, writes.get());
                    fields.get(2).setText("41");
                    press(window, "Record data");
                    pump(() -> text().contains("Duplicate day."));
                    assertTrue("Business failure retains the form", getWindows().contains(window));
                    press(window, "Record data");
                    pump(() -> !getWindows().contains(window));
                }
            };
            try (UiTasks tasks = new UiTasks(gui)) { new StockScreen(gui, tasks, service).show(); }
            assertEquals(2, writes.get());
        }
    }

    private static StockQuote quote(String symbol) {
        return new StockQuote(symbol, LocalDateTime.of(2026, 12, 3, 0, 0), 41, 44, 40, 42.25, 100);
    }

    private abstract static class TestGui extends MultiWindowTextGUI {
        private final DefaultVirtualTerminal terminal;
        TestGui(TerminalScreen screen, DefaultVirtualTerminal terminal) {
            super(screen); this.terminal = terminal; setTheme(TuiStyle.theme());
        }
        abstract void interact(Window window) throws Exception;
        @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
            addWindow(window);
            try { updateScreen(); interact(window); }
            catch (Exception error) { throw new AssertionError(error); }
            finally { window.close(); }
            return this;
        }
        void press(Window window, String label) throws Exception {
            Button button = components(window.getComponent(), Button.class).stream()
                    .filter(b -> b.getLabel().equals(label)).findFirst().orElseThrow();
            assertTrue("Button is enabled", button.isEnabled());
            button.takeFocus(); handleInput(new KeyStroke(KeyType.Enter));
        }
        void pump(BooleanSupplier done) throws Exception {
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            do { getGUIThread().processEventsAndUpdate(); Thread.sleep(5); }
            while (!done.getAsBoolean() && System.nanoTime() < deadline);
            assertTrue("Stock screen updated", done.getAsBoolean());
        }
        String text() {
            StringBuilder text = new StringBuilder();
            for (int y = 0; y < terminal.getTerminalSize().getRows(); y++) {
                for (int x = 0; x < terminal.getTerminalSize().getColumns(); x++)
                    text.append(terminal.getCharacter(x, y).getCharacterString());
                text.append('\n');
            }
            return text.toString();
        }
    }

    private static <T> List<T> components(Component root, Class<T> type) {
        List<T> found = new ArrayList<>();
        if (type.isInstance(root)) found.add(type.cast(root));
        if (root instanceof Container container)
            for (Component child : container.getChildren()) found.addAll(components(child, type));
        return found;
    }
}
