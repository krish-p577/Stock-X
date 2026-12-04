package cs.toronto.edu;

import junit.framework.TestCase;

public class MainTest extends TestCase {
    public void testDefaultTuiAndExplicitLegacyMode() {
        assertEquals(Main.LaunchMode.TUI, Main.launchMode(new String[0]));
        assertEquals(Main.LaunchMode.TUI, Main.launchMode(new String[]{"--tui"}));
        assertEquals(Main.LaunchMode.CLI, Main.launchMode(new String[]{"--cli"}));
        assertEquals(Main.LaunchMode.WEB, Main.launchMode(new String[]{"--web"}));
        assertEquals(Main.LaunchMode.HELP, Main.launchMode(new String[]{"--help"}));
        assertEquals(Main.LaunchMode.HELP, Main.launchMode(new String[]{"-h"}));
    }

    public void testInvalidArgumentsDoNotSelectAnInterface() {
        for (String[] args : new String[][]{{"--unknown"}, {"--cli", "--tui"}, {"--tui", "extra"}}) {
            try { Main.launchMode(args); fail("Invalid arguments must be rejected"); }
            catch (IllegalArgumentException expected) { assertNotNull(expected.getMessage()); }
        }
    }
}
