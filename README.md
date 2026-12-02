# Stock-X
( currently in progress ! ) 

Build and track the portfolios of you and your friends. 

stack
- PostgreSQL
- Java
- TUI (tbd) 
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


The starter still inserts into and queries `testtbl`. Creating `mydb` alone does not create this table. Run this once:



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
[] register and log in
[] each user has portfolios
    they can add stocks and stuff to it? 
[] each user has stock lists
    can manage in the same way they manage their portfolios
[] Analyize and predict the performance of stocks, portfolios and stocklists, based on historical performance
    a lot but should be chill icl
[] send friend requests, view and accept friend requests, view and remove existing friends
[] share stocklists with friends to **request reviews**
    probably have to update the database here to allow friends to share stocklists
[] make stock lists public and have publicly avaliable reviews
