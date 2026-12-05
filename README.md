# Stock-X

### Web UI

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
In a portfolio, Show statistics calculates price CV, beta relative to the
equal-weight portfolio basket, and covariance of daily returns from
up to 60 shared closing dates. Fewer than 11 common dates show unavailable
values. Statistics are read-only and use `allStockDailyInfo`.

With Java 24, PostgreSQL running, and the schema loaded, start it from the project
directory:

```text
mvn compile exec:java "-Dexec.mainClass=cs.toronto.edu.Main" "-Dexec.args=--web"
```

Open `http://127.0.0.1:7070` in a browser and sign in or create an account.
Existing databases need `schema/migrations/20261204_unique_accounts.sql` to
reject duplicate usernames and emails during account creation.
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

### Launch modes and shared logic

The web UI is the default. From the project directory, launch it with Java 24
and Maven:

```text
mvn compile exec:java "-Dexec.mainClass=cs.toronto.edu.Main"
```

The original command line interface remains available with `--cli`:

```text
mvn compile exec:java "-Dexec.mainClass=cs.toronto.edu.Main" "-Dexec.args=--cli"
```

The web adapter handles requests and display;
the CLI and web UI use the same authentication, portfolio, stock, stocklist,
friend, review, and analysis services. Business rules and SQL remain in those
services.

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

The opt-in web integration check starts a short-lived HTTP server against a
disposable PostgreSQL schema, exercises account creation, portfolios, stocks,
friends, stocklists, reviews, and analysis, then stops the server and removes
the schema:

```text
mvn test-compile exec:java "-Dexec.classpathScope=test" "-Dexec.mainClass=cs.toronto.edu.web.WebDatabaseIntegrationCheck"
```

Existing data-source behavior is preserved: Stocks and stocklist values use
`allStockDailyInfo`, including newly entered data; Analysis also uses this view.
Portfolio trading/values use historical `stockDailyInfo`. Analysis simulation is the existing
random model, and graphs remain deferred. Schema changes for existing databases
must be applied through the scripts in `schema/migrations`, not by rerunning
`schema.sql` over existing tables.

Build and track the portfolios of you and your friends. 

stack
- PostgreSQL
- Java
- Javalin web UI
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
