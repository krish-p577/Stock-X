package cs.toronto.edu.tui;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.gui2.*;
import cs.toronto.edu.Portfolio.PortfolioService;
import cs.toronto.edu.Portfolio.PortfolioService.OperationResult;
import cs.toronto.edu.Portfolio.PortfolioService.PortfolioSummary;
import java.math.BigDecimal;
import java.util.*;

/** Input collection only; services retain permissions, validation and transactions. */
final class PortfolioForms {
    private final MultiWindowTextGUI gui;
    private final UiTasks tasks;
    private final PortfolioService service;

    PortfolioForms(MultiWindowTextGUI gui, UiTasks tasks, PortfolioService service) {
        this.gui = gui; this.tasks = tasks; this.service = service;
    }

    String create() {
        return form("Create portfolio", null, List.of("Name"), values -> {
            String name = values.get(0).trim();
            if (name.isEmpty()) throw new IllegalArgumentException("Enter a portfolio name.");
            return () -> new OperationResult(true, "Created portfolio " + service.createPortfolio(name) + ".");
        });
    }

    String cash(PortfolioSummary portfolio, boolean deposit) {
        return form(deposit ? "Deposit" : "Withdraw", portfolio, List.of("Amount"), values -> {
            BigDecimal amount = money(values.get(0));
            return () -> deposit ? service.depositPortfolio(portfolio.id(), amount)
                    : service.withdrawPortfolio(portfolio.id(), amount);
        });
    }

    String trade(PortfolioSummary portfolio, boolean buy) {
        return form(buy ? "Buy stock" : "Sell stock", portfolio, List.of("Stock symbol", "Shares"), values -> {
            String symbol = values.get(0).trim();
            if (symbol.isEmpty()) throw new IllegalArgumentException("Enter a stock symbol.");
            int shares;
            try { shares = Integer.parseInt(values.get(1).trim()); }
            catch (NumberFormatException e) { throw new IllegalArgumentException("Enter a whole number of shares."); }
            int count = shares;
            return () -> buy ? service.buyStock(portfolio.id(), symbol, count)
                    : service.sellStock(portfolio.id(), symbol, count);
        });
    }

    String transfer(PortfolioSummary portfolio) {
        return form("Transfer cash", portfolio, List.of("Destination portfolio ID", "Amount"), values -> {
            int target;
            try { target = Integer.parseInt(values.get(0).trim()); }
            catch (NumberFormatException e) { throw new IllegalArgumentException("Enter a destination portfolio ID."); }
            BigDecimal amount = money(values.get(1));
            return () -> service.transferCash(portfolio.id(), target, amount);
        });
    }

    private static BigDecimal money(String text) {
        try { return new BigDecimal(text.trim()); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Enter an amount like 100 or 25.50."); }
    }

    @FunctionalInterface
    private interface Prepare { UiTasks.Work<OperationResult> prepare(List<String> values); }

    private String form(String title, PortfolioSummary portfolio, List<String> labels, Prepare prepare) {
        BasicWindow window = TuiStyle.page(title);
        Panel panel = new Panel(new LinearLayout(Direction.VERTICAL));
        panel.addComponent(TuiStyle.heading("stock-x / portfolios / " + title));
        if (portfolio != null) panel.addComponent(new Label("Portfolio " + portfolio.id() + ": " + portfolio.name()));
        List<TextBox> fields = new ArrayList<>();
        for (String label : labels) {
            panel.addComponent(new Label(label));
            TextBox field = new TextBox(new TerminalSize(28, 1));
            fields.add(field); panel.addComponent(field);
        }
        Label status = new Label("Tab: move focus | Enter: select");
        Button submit = new Button(title);
        Button cancel = new Button("Back", window::close);
        String[] outcome = {null};
        submit.addListener(button -> {
            try {
                UiTasks.Work<OperationResult> work = prepare.prepare(fields.stream().map(TextBox::getText).toList());
                tasks.submit(List.of(submit, cancel), status, work, result -> {
                    if (result.success()) { outcome[0] = result.message(); window.close(); }
                    else { status.setText(result.message()); fields.get(0).takeFocus(); }
                });
            } catch (IllegalArgumentException error) { status.setText(error.getMessage()); }
        });
        panel.addComponent(submit); panel.addComponent(cancel); panel.addComponent(status);
        window.setComponent(panel);
        gui.addWindowAndWait(window);
        return outcome[0];
    }
}
