# Stock-X

### Web UI preview

The web UI reuses the existing authentication, portfolio, and stock services. It
supports account creation, sign in, sign out, portfolio creation and browsing, cash deposits,
withdrawals and transfers, buying or selling shares, looking up the latest stock
quote, recording daily stock data, and browsing owned, shared, and public
stocklists. For lists you own, you can create or delete a list, add or remove
stocks, change visibility, and share or stop sharing with a friend by username.
On an accessible list, you can read visible reviews and write, edit, or delete
your own. List owners can remove another review. Private shared viewers see only
their own reviews; public viewers and owners see all. The stocklist page also
lets you delete your own review by list ID after access has been revoked.
The Friends page lets you send a request using a username and email, accept or
decline received requests, and see current friends. Analysis shows historical
closing prices and simulated prices for the six existing intervals in a plain
table. Simulation uses the existing random model and is labeled accordingly.
The web UI runs on the same Java process as the API, so there is no separate
frontend build.

With Java 24, PostgreSQL running, and the schema loaded, start it from the project
directory:

```text
mvn compile exec:java "-Dexec.mainClass=cs.toronto.edu.Main" "-Dexec.args=--web"
```

Open `http://127.0.0.1:7070` in a browser and sign in or create an account.
After changing Java routes or rebuilding, stop the running web server with Ctrl+C
and start it again. Maven does not hot reload the server's classes; an older
process on port 7070 will keep serving its original routes.
The default database connection is
`jdbc:postgresql://127.0.0.1:5433/mydb` with user/password `postgres`.
Set `STOCKX_DB_URL`, `STOCKX_DB_USER`, `STOCKX_DB_PASSWORD`, or `STOCKX_WEB_PORT`
to override those values. The server listens on `127.0.0.1` only.

Each API request opens and closes its own database connection. Browser sessions
keep users separate; portfolio ownership checks remain in `PortfolioService`.
The Stocks page reads the combined `allStockDailyInfo` view and writes new rows
through `StockService`. Portfolio trading still uses historic `stockDailyInfo`
prices, as it does in the other interfaces, so a newly recorded price alone does
not make a stock tradeable in a portfolio.
The web adapter lives in `src/main/java/cs/toronto/edu/web` and
`src/main/resources/web`. Run `mvn test` for the service and HTTP checks.

### Terminal interface

The TUI supports login, registration, portfolio browsing, creating portfolios,
deposits, withdrawals, buying/selling stocks, cash transfers, latest stock quotes,
recording daily stock data, stocklist management and reviews, friend requests,
Analysis, and logout.
The TUI is the default. From the project directory, launch it with Java 24 and Maven:

```text
mvn compile exec:java "-Dexec.mainClass=cs.toronto.edu.Main"
```

The original interface remains available with `--cli`:

```text
mvn compile exec:java "-Dexec.mainClass=cs.toronto.edu.Main" "-Dexec.args=--cli"
```

`--tui` still works explicitly. Use `--help` for launch options. Use a terminal
area of at least 80 columns by 24 rows for the full layouts. Resizing retains
the current view; tables and long review text scroll with arrow keys when focused.

The interface uses the Tokyo Night palette with bordered, top-left pages,
`// action \\` buttons, and an 18-point font in the Swing terminal window.
After login, choose Portfolios, Stocks, Stocklists, Friends, or Analysis from the main menu. Back returns to
that menu; Log out ends the session and Quit closes the application.
Stocks supports looking up the latest available quote and recording daily data
for an existing or new symbol. Dates use YYYY-MM-DD; prices must be finite and
positive, and volume must be a non-negative whole number.
Stocklists combines owned, shared, and public lists in a bordered table with an
active-list label. Use Up/Down to choose a list and Tab to move to its actions.
Owners can add/remove stocks, change visibility, share/unshare with friends, and
delete a list after confirmation. Shared and public lists owned by others are
read-only. Create adds a new list; Refresh keeps the active list by ID when possible.
Choose Reviews for the active stocklist to read full reviews, write or edit your
own review (up to 4000 characters, including line breaks), or delete your review.
The editor preloads your existing text. Owners can remove a selected review;
deletion confirmations default to Cancel. Owners and viewers of public lists can
read all reviews, while viewers of shared, non-public lists see only their own.
If access to a list has been revoked, Delete my review by ID in the Stocklists
menu still lets you remove your own review using the known list ID. It asks for
confirmation and does not allow deleting someone else's review.
Friends lets you send a request using a username and email, view received pending
requests, accept or decline the selected request, and view current friends.
Request selection uses both the requester's ID and email; refreshed requests
cannot accidentally target another user at the same table position.
Analysis shows historical closing prices or simulated future prices in a bordered,
scrollable table. Enter a symbol and choose a week, month, quarter, year, five years,
or ten years. Historical intervals end at the time of the request; older datasets
may have no prices in recent intervals. Both queries use the existing
`allStockDailyInfo` view, combining historical and newly recorded prices.
Simulation preserves the original last-30-close
average, random daily changes and growth formula, including calendar weekends.
It is labeled as a random simulation. Charts are deferred; analysis currently
uses tables.
Use Tab/Shift+Tab to move between controls, arrow keys to select table rows, and
Enter to activate buttons or open a portfolio. The portfolio screen provides
an Active portfolio label and a persistent row highlight. Use Up/Down while the
table is focused to choose a portfolio, then Tab to its actions. Refresh keeps
the same portfolio selected by ID. Portfolio and stock-holdings tables have
their own borders. The portfolio screen also provides
Refresh, Log out, and Quit actions. On Windows the application explicitly opens
Lanterna's Swing terminal window, including when launched from PowerShell or an
IDE. No switch to `javaw` is required. The TUI requires a graphical Windows
desktop; it does not render inside PowerShell or Windows Terminal. On Linux/macOS,
Lanterna retains its normal terminal detection. For terminal-only use on Windows,
run with a Linux JDK inside WSL (and configure its database connection as needed).

The `tui` package owns rendering and navigation. Authentication and portfolio
queries return plain Java values; both interfaces call the same services. Database
work is serialized on a background worker so the UI remains responsive. Portfolio
records and operation results live inside `PortfolioService`; the TUI collects
input and displays results, while that service retains validation and transactions.
Stock quote records and results are nested in `StockService`, sharing the same
queries and transaction code between the CLI and TUI.
Stocklist records and outcomes are nested in `StocklistService`; permission checks
and SQL remain there, while the TUI handles forms, selection and presentation.
`FriendsService` owns friendship queries and validation, while the existing
`Friends` class remains the CLI menu. `AnalysisService` owns the analysis queries
and simulation, while `Analysis` remains its CLI adapter. Analysis data records
are nested in that service, like the other feature services.
`ReviewService` owns review visibility and author/owner checks, and returns nested
review records and operation outcomes. Both interfaces use these same operations.
Run `mvn test` for service and headless interface regression checks.

The opt-in PostgreSQL integration check covers real queries and service mutations
in a new disposable schema, including full portfolio sales and review visibility.
It uses savepoints for service transactions and rolls back all fixtures and the
schema. It requires permission to create schemas; it does not modify existing
application rows. Run it from the project directory with PostgreSQL available:

```text
mvn test-compile exec:java "-Dexec.classpathScope=test" "-Dexec.mainClass=cs.toronto.edu.integration.DatabaseIntegrationCheck"
```

It defaults to the local application database. Override `STOCKX_TEST_DB_URL`,
`STOCKX_TEST_DB_USER`, and `STOCKX_TEST_DB_PASSWORD` for a different test database.
The regular `mvn test` suite does not require PostgreSQL.

Existing data-source behavior is preserved: Stocks and stocklist values use
`allStockDailyInfo`, including newly entered data; Analysis also uses this view.
Portfolio trading/values use historical `stockDailyInfo`. Analysis simulation is the existing
random model, and graphs remain deferred. Schema changes for existing databases
must be applied through the scripts in `schema/migrations`, not by rerunning
`schema.sql` over existing tables.

( currently in progress ! ) 

Build and track the portfolios of you and your friends. 

stack
- PostgreSQL
- Java
- Lanterna TUI
- GCP VM 


## to run it

Check your terminal setup:

```text
java -version
javac -version
mvn -version
```

Start Docker Desktop before running Docker commands on Windows or macOS. Java runs on your computer and connects to PostgreSQL inside Docker; a separate local PostgreSQL installation is not needed.

For a new development database, run this once (the same command works in PowerShell, Bash, and Zsh):

```text
docker run --name cscc43-postgres -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=mydb -p 127.0.0.1:5433:5432 -v cscc43-pgdata:/var/lib/postgresql -d postgres:19
```

Check that the server is ready:

```text
docker ps
docker logs cscc43-postgres
docker exec cscc43-postgres pg_isready -U postgres -d mydb
```


### to compile and run 

From the directory containing `pom.xml`, run:

```text
mvn compile
mvn exec:java "-Dexec.mainClass=cs.toronto.edu.Main"
```


to fill the database with the tables created from schema.sql run this in powershell
``` Get-Content -Raw .\schema\schema.sql | docker exec -i cscc43-postgres psql -U postgres -d mydb```


### Import stock symbols and daily history

After applying `schema.sql`, copy the CSV and import script into the running
container, then open psql. Run these commands in PowerShell from the project folder.

```powershell
docker cp .\SP500History.csv cscc43-postgres:/tmp/SP500History.csv
docker cp .\schema\import_stock_history.sql cscc43-postgres:/tmp/import_stock_history.sql
docker exec -it cscc43-postgres psql -U postgres -d mydb
```

At the `mydb=#` prompt, run the import once for this dataset.

```sql
\set ON_ERROR_STOP on
\set history_csv /tmp/SP500History.csv
BEGIN;
\i /tmp/import_stock_history.sql
```

If the script succeeds, run `COMMIT;` to save the symbols in `Stock` and the
daily rows in `stockDailyInfo`. If it reports an error, run `ROLLBACK;`.


# Tasks
- [X] register and log in

- [X] each user has portfolios
    they can add stocks and stuff to it? 
- [X] each user has stock lists
    can manage in the same way they manage their portfolios
- [X] Analyize and predict the performance of stocks, portfolios and stocklists, based on historical performance
    a lot but should be chill icl
- [X] send friend requests, view and accept friend requests, view and remove existing friends
- [ ] share stocklists with friends to **request reviews**
    probably have to update the database here to allow friends to share stocklists
- [ ] make stock lists public and have publicly avaliable reviews
