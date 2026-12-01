-- check one check two
CREATE TABLE Users (
    userId INT,
    username VARCHAR(100),
    email VARCHAR(50),
    PRIMARY KEY(userId, email)
);

ALTER TABLE Users
    ADD COLUMN IF NOT EXISTS passwordHash TEXT NOT NULL;    


CREATE TABLE Stock (
    symbol VARCHAR(10) PRIMARY KEY,
    stockName VARCHAR(100)
);

CREATE TABLE Stocklist(
    stocklistId INT PRIMARY KEY,
    visibility INT,
    stocklistName VARCHAR(100)
);

CREATE TABLE Portfolio(
    portfolioId INT PRIMARY KEY,
    portfolioName VARCHAR(100),
    cashAmount REAL
);

CREATE TABLE Reviews(
    userId INT,
    email VARCHAR (50),
    FOREIGN KEY (userId, email) REFERENCES Users(userId, email),
    stocklistId INT,
    FOREIGN KEY (stocklistId) REFERENCES Stocklist(stocklistId),
    PRIMARY KEY (userId, email, stocklistId),
    content VARCHAR(9000),
    createdAt TIMESTAMP,
    modifiedAt TIMESTAMP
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
    volume REAL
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
    shares INT,
    PRIMARY KEY (portfolioId, symbol)
);

CREATE TABLE stocklistHasStock(
    stocklistId INT,
    FOREIGN KEY (stocklistId) REFERENCES Stocklist(stocklistId),
    symbol VARCHAR(10),
    FOREIGN KEY (symbol) REFERENCES Stock(symbol),
    shares INT,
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
