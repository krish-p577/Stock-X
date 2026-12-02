-- Run with psql --single-transaction and set history_csv to the path inside Docker.
CREATE TEMP TABLE stockHistoryImport (LIKE stockDailyInfo) ON COMMIT DROP;

COPY stockHistoryImport (timestamp, openAt, high, low, closeAt, volume, symbol)
FROM :'history_csv'
WITH (FORMAT csv, HEADER true);

INSERT INTO Stock (symbol)
SELECT DISTINCT symbol FROM stockHistoryImport
ON CONFLICT (symbol) DO NOTHING;

INSERT INTO stockDailyInfo (timestamp, openAt, high, low, closeAt, volume, symbol)
SELECT timestamp, openAt, high, low, closeAt, volume, symbol
FROM stockHistoryImport;
