package cs.toronto.edu.tui;

import com.googlecode.lanterna.gui2.Button;
import com.googlecode.lanterna.gui2.Label;
import com.googlecode.lanterna.gui2.MultiWindowTextGUI;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Serializes access to the shared connection and marshals results to the UI thread. */
final class UiTasks implements AutoCloseable {
    @FunctionalInterface
    interface Work<T> { T run() throws Exception; }

    private final MultiWindowTextGUI gui;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private boolean busy;

    UiTasks(MultiWindowTextGUI gui) { this.gui = gui; }

    boolean isBusy() { return busy; }

    <T> void submit(List<Button> controls, Label status, Work<T> work, Consumer<T> success) {
        submit(controls, status, work, success, () -> { });
    }

    <T> void submit(List<Button> controls, Label status, Work<T> work, Consumer<T> success,
            Runnable failure) {
        if (busy) return;
        busy = true;
        controls.forEach(button -> button.setEnabled(false));
        status.setText("Working...");
        executor.submit(() -> {
            try {
                T result = work.run();
                gui.getGUIThread().invokeLater(() -> {
                    finish(controls, status);
                    success.accept(result);
                });
            } catch (Exception error) {
                gui.getGUIThread().invokeLater(() -> {
                    finish(controls, status);
                    failure.run();
                    TuiStyle.message(gui, "Request failed",
                            "The operation could not be completed. Check the database connection and try again.");
                });
            }
        });
    }

    private void finish(List<Button> controls, Label status) {
        busy = false;
        controls.forEach(button -> button.setEnabled(true));
        status.setText("Tab: move focus | Enter: select");
    }

    @Override public void close() {
        executor.shutdown();
        boolean interrupted = false;
        // The owning connection must remain open until all database work has finished.
        while (!executor.isTerminated()) {
            try { executor.awaitTermination(1, TimeUnit.SECONDS); }
            catch (InterruptedException error) { interrupted = true; }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }
}
