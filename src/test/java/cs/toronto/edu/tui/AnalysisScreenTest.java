package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.TerminalScreen;
import com.googlecode.lanterna.terminal.virtual.DefaultVirtualTerminal;
import cs.toronto.edu.Analysis.AnalysisService;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import junit.framework.TestCase;

public class AnalysisScreenTest extends TestCase {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);

    public void testHistoricalBoundsNormalizationAndEmptyResultsClearOldRows() throws Exception {
        Thread ui = Thread.currentThread();
        AnalysisService service = new AnalysisService(null) {
            @Override public List<ClosingPrice> getHistoricalPrices(String symbol, LocalDateTime from, LocalDateTime to) {
                assertNotSame(ui, Thread.currentThread());
                assertEquals(NOW.minusYears(5), from); assertEquals(NOW, to);
                return symbol.equals("AAPL") ? List.of(new ClosingPrice(NOW.minusDays(1), 142.25),
                        new ClosingPrice(NOW, null)) : List.of();
            }
        };
        try (Fixture fixture = new Fixture()) {
            TestGui gui = new TestGui(fixture) {
                @Override void interact(Window window) throws Exception {
                    TextBox symbol = components(window.getComponent(), TextBox.class).get(0);
                    ComboBox<?> interval = components(window.getComponent(), ComboBox.class).get(0);
                    interval.setSelectedIndex(4);
                    symbol.setText(" aapl "); press(window, "Historical prices");
                    pump(() -> text().contains("2 historical prices."));
                    assertEquals("AAPL", symbol.getText());
                    assertTrue(text().contains("Historical prices: AAPL / Five years"));
                    assertTrue(text().contains("142.25")); assertTrue(text().contains("n/a"));
                    symbol.setText("missing"); press(window, "Historical prices");
                    pump(() -> text().contains("No historical closing prices found in this interval."));
                    assertFalse(text().contains("142.25"));
                    assertTrue(text().contains("Historical prices: MISSING / Five years"));
                    press(window, "Back to menu");
                }
            };
            try (UiTasks tasks = new UiTasks(gui)) { new AnalysisScreen(gui, tasks, service, CLOCK).show(); }
        }
    }

    public void testSimulationUsesFutureIntervalOnWorkerAndRequiresSymbol() throws Exception {
        Thread ui = Thread.currentThread();
        AtomicInteger calls = new AtomicInteger();
        AnalysisService service = new AnalysisService(null) {
            @Override public List<SimulatedPrice> simulatePrices(String symbol, LocalDateTime now, LocalDate end) {
                assertNotSame(ui, Thread.currentThread()); assertEquals("MSFT", symbol);
                assertEquals(NOW, now); assertEquals(NOW.toLocalDate().plusYears(10), end);
                calls.incrementAndGet();
                return List.of(new SimulatedPrice(NOW.toLocalDate().plusDays(1), 98.75));
            }
        };
        try (Fixture fixture = new Fixture()) {
            TestGui gui = new TestGui(fixture) {
                @Override void interact(Window window) throws Exception {
                    press(window, "Simulate prices"); updateScreen();
                    assertTrue(text().contains("Enter a stock symbol.")); assertEquals(0, calls.get());
                    components(window.getComponent(), TextBox.class).get(0).setText(" msft ");
                    components(window.getComponent(), ComboBox.class).get(0).setSelectedIndex(5);
                    press(window, "Simulate prices");
                    pump(() -> text().contains("1 simulated prices."));
                    assertTrue(text().contains("Simulated prices: MSFT / Ten years"));
                    assertTrue(text().contains("98.75"));
                    assertTrue(text().contains("random changes"));
                    press(window, "Back to menu");
                }
            };
            try (UiTasks tasks = new UiTasks(gui)) { new AnalysisScreen(gui, tasks, service, CLOCK).show(); }
            assertEquals(1, calls.get());
        }
    }

    private static final class Fixture implements AutoCloseable {
        final DefaultVirtualTerminal terminal = new DefaultVirtualTerminal(new TerminalSize(80, 24));
        final TerminalScreen screen;
        Fixture() throws Exception { screen = new TerminalScreen(terminal); screen.startScreen(); }
        @Override public void close() throws Exception { screen.close(); }
    }

    private abstract static class TestGui extends MultiWindowTextGUI {
        private final DefaultVirtualTerminal terminal;
        TestGui(Fixture fixture) { super(fixture.screen); terminal = fixture.terminal; setTheme(TuiStyle.theme()); }
        abstract void interact(Window window) throws Exception;
        @Override public WindowBasedTextGUI addWindowAndWait(Window window) {
            addWindow(window);
            try { updateScreen(); interact(window); }
            catch (Exception e) { throw new AssertionError(e); }
            finally { window.close(); }
            return this;
        }
        void press(Window window, String label) {
            Button button = components(window.getComponent(), Button.class).stream()
                    .filter(b -> b.getLabel().equals(label)).findFirst().orElseThrow();
            assertTrue(button.isEnabled()); button.takeFocus(); handleInput(new KeyStroke(KeyType.Enter));
        }
        void pump(BooleanSupplier done) throws Exception {
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            do { getGUIThread().processEventsAndUpdate(); Thread.sleep(5); }
            while (!done.getAsBoolean() && System.nanoTime() < deadline);
            assertTrue("Analysis screen updated", done.getAsBoolean());
        }
        String text() {
            StringBuilder result = new StringBuilder();
            for (int y = 0; y < terminal.getTerminalSize().getRows(); y++) {
                for (int x = 0; x < terminal.getTerminalSize().getColumns(); x++)
                    result.append(terminal.getCharacter(x, y).getCharacterString());
                result.append('\n');
            }
            return result.toString();
        }
    }

    private static <T> List<T> components(Component component, Class<T> type) {
        List<T> found = new ArrayList<>();
        if (type.isInstance(component)) found.add(type.cast(component));
        if (component instanceof Container container)
            for (Component child : container.getChildren()) found.addAll(components(child, type));
        return found;
    }
}
