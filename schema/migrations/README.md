# Existing database migrations

`schema.sql` creates a new database's tables. It does not update existing tables.
Apply a migration once to an existing database after taking a backup.

## 20261204_unique_accounts.sql

Adds unique username and email constraints so account creation cannot reuse
either identifier. It also requires a non-null username. The migration checks
existing rows first and rolls back if usernames or emails conflict; it never
merges or deletes accounts because their IDs are referenced elsewhere. It is
safe to rerun.

If it reports duplicates, inspect them before deciding which account to keep:

```sql
SELECT username, count(*) FROM Users GROUP BY username HAVING count(*) > 1;
SELECT email, count(*) FROM Users GROUP BY email HAVING count(*) > 1;
```

From the Stock-X directory in PowerShell:

```powershell
docker cp .\schema\migrations\20261204_unique_accounts.sql cscc43-postgres:/tmp/stockx_unique_accounts.sql
docker exec cscc43-postgres psql -U postgres -d mydb -v ON_ERROR_STOP=1 -f /tmp/stockx_unique_accounts.sql
```

## 20261204_reviews_content_timestamps.sql

Sets review content to `VARCHAR(4000) NOT NULL` and both timestamps to
`TIMESTAMP NOT NULL DEFAULT now()`. Existing null or oversized content is rejected
without truncation. Missing timestamps use the other timestamp when available,
otherwise migration time. Existing non-null timestamps are preserved.
The migration is transactional and safe to rerun.

```powershell
docker cp .\schema\migrations\20261204_reviews_content_timestamps.sql cscc43-postgres:/tmp/stockx_reviews_migration.sql
docker exec cscc43-postgres psql -U postgres -d mydb -v ON_ERROR_STOP=1 -f /tmp/stockx_reviews_migration.sql
```

`modifiedAt` defaults on insertion; updates to a review must explicitly set it
(the migration does not create an automatic update trigger).

## 20261203_align_existing_database.sql

This migration updates the original local schema to the schema dated 2026-12-03.
It adds generated IDs, converts `visibility` to `isPublic`, applies the new
portfolio and holdings constraints, and converts historical volumes to `BIGINT`.
The existing `newStockDailyInfo` table is retained and `allStockDailyInfo` is rebuilt.
The extra live `Stock.stockName` column is intentionally preserved.

The script assumes `newStockDailyInfo` and `allStockDailyInfo` already exist, as
they did in the inspected local database. It rejects incompatible data and rolls
back on errors. It is not intended to be run again or against a fresh schema.
Legacy visibility values map as follows: `0` or `NULL` becomes private, `1`
becomes public; any other value requires manual review before migration.
Existing cash amounts are converted to two decimal places, as required by the
new schema. Generated IDs start above the largest existing ID.

From the Stock-X directory in PowerShell:

```powershell
docker cp .\schema\migrations\20261203_align_existing_database.sql cscc43-postgres:/tmp/stockx_migration.sql
docker exec cscc43-postgres psql -U postgres -d mydb -v ON_ERROR_STOP=1 -f /tmp/stockx_migration.sql
```

Local backups belong in `backups/`, which is ignored by Git and retained across
Maven builds and `mvn clean`. Keep backups out of source control.
