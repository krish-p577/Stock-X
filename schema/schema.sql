-- check one check two
CREATE TABLE Users (
    userId INT GENERATED ALWAYS AS IDENTITY,
    username VARCHAR(100) NOT NULL UNIQUE,
    email VARCHAR(50) NOT NULL UNIQUE,
    passwordHash TEXT NOT NULL,
    PRIMARY KEY(userId, email)
);

CREATE TABLE Stock (
    symbol VARCHAR(10) PRIMARY KEY
);

CREATE TABLE Stocklist(
    stocklistId INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    isPublic BOOLEAN NOT NULL DEFAULT FALSE,
    stocklistName VARCHAR(100) NOT NULL
);

CREATE TABLE Portfolio(
    portfolioId INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolioName VARCHAR(100) NOT NULL,
    cashAmount NUMERIC(14,2) NOT NULL DEFAULT 0 CHECK (cashAmount >=0)
);

CREATE TABLE Reviews(
    userId INT,
    email VARCHAR (50),
    FOREIGN KEY (userId, email) REFERENCES Users(userId, email),
    stocklistId INT,
    FOREIGN KEY (stocklistId) REFERENCES Stocklist(stocklistId),
    PRIMARY KEY (userId, email, stocklistId),
    content VARCHAR(4000) NOT NULL,
    createdAt TIMESTAMP NOT NULL DEFAULT now(),
    modifiedAt TIMESTAMP NOT NULL DEFAULT now()
);

CREATE TABLE stockDailyInfo(
    symbol VARCHAR(10),
    FOREIGN KEY (symbol) REFERENCES Stock(symbol),
    timestamp TIMESTAMP,
    PRIMARY KEY(symbol,timestamp),
    openAt REAL,
    high REAL,
    low REAL,
    closeAt REAL,
    volume BIGINT
);

CREATE TABLE Friends(
    requesterId INT,
    requesterEmail VARCHAR(50),
    FOREIGN KEY (requesterId, requesterEmail) REFERENCES Users(userId, email),
    receiverId INT,
    receiverEmail VARCHAR(50),
    FOREIGN KEY (receiverId, receiverEmail) REFERENCES Users(userId, email),
    status VARCHAR(50),
    timestamp TIMESTAMP,
    PRIMARY KEY (requesterId, requesterEmail, receiverId, receiverEmail)
);

CREATE TABLE canViewStocklist(
    userId INT,
    email VARCHAR(50),
    FOREIGN KEY (userId, email) REFERENCES Users(userId, email),
    stocklistId INT,
    FOREIGN KEY (stocklistId) REFERENCES Stocklist(stocklistId),
    PRIMARY KEY (userId, email, stocklistId)
);

CREATE TABLE portfolioHasStock(
    portfolioId INT,
    FOREIGN KEY (portfolioId) REFERENCES Portfolio(portfolioId),
    symbol VARCHAR(10),
    FOREIGN KEY (symbol) REFERENCES Stock(symbol),
    shares INT NOT NULL CHECK (shares > 0),
    PRIMARY KEY (portfolioId, symbol)
);

CREATE TABLE stocklistHasStock(
    stocklistId INT,
    FOREIGN KEY (stocklistId) REFERENCES Stocklist(stocklistId),
    symbol VARCHAR(10),
    FOREIGN KEY (symbol) REFERENCES Stock(symbol),
    shares INT NOT NULL CHECK (shares > 0),
    PRIMARY KEY (stocklistId, symbol)
);

CREATE TABLE ownsPortfolio(
    portfolioId INT PRIMARY KEY,
    FOREIGN KEY (portfolioId) REFERENCES Portfolio(portfolioId),
    userId INT NOT NULL,
    email VARCHAR(50) NOT NULL,
    FOREIGN KEY (userId, email) REFERENCES Users(userId, email)
);

CREATE TABLE ownsStocklist(
    stocklistId INT PRIMARY KEY,
    FOREIGN KEY (stocklistId) REFERENCES Stocklist(stocklistId),
    userId INT NOT NULL,
    email VARCHAR(50) NOT NULL,
    FOREIGN KEY (userId, email) REFERENCES Users(userId, email)
);

CREATE TABLE newStockDailyInfo(
    symbol VARCHAR(10),
    FOREIGN KEY (symbol) REFERENCES Stock(symbol),
    timestamp TIMESTAMP,
    PRIMARY KEY(symbol,timestamp),
    openAt REAL,
    high REAL,
    low REAL,
    closeAt REAL,
    volume BIGINT
);

CREATE VIEW allStockDailyInfo AS
    SELECT symbol, timestamp, openAt, high, low, closeAt, volume FROM stockDailyInfo
    UNION ALL
    SELECT symbol, timestamp, openAt, high, low, closeAt, volume FROM newStockDailyInfo;

-------------  Indexes  ------------------------------------------

CREATE INDEX idx_ownsportfolio_user ON ownsPortfolio (userId, email);
CREATE INDEX idx_ownsstocklist_user ON ownsStocklist (userId, email);

-- Reading a lists reviews

CREATE INDEX idx_reviews_list ON Reviews (stocklistId, createdAt);

-- Shares and deleting lists

CREATE INDEX idx_canview_list ON canViewStocklist (stocklistId);

-- Friend requests

CREATE INDEX idx_friends_receiver ON Friends (receiverId, receiverEmail, status);
