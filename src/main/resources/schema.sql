CREATE TABLE IF NOT EXISTS accounts (
    id VARCHAR(36) PRIMARY KEY,
    balance BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT valid_balance CHECK (balance >= 0 AND balance <= 9007199254740991)
);
