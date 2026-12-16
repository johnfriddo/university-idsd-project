-- Database schema, run at every start (the tables are created only if missing).

-- One reading of the plant every 15 minutes, with the quantities used by the analyses.
-- revision counts the corrections in force (0 for a reading as imported or inserted).
CREATE TABLE IF NOT EXISTS reading (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    reading_time TIMESTAMP        NOT NULL UNIQUE,
    energy_wh    INT              NOT NULL,
    ghi          DOUBLE PRECISION NOT NULL,
    temperature  DOUBLE PRECISION NOT NULL,
    is_sun       BOOLEAN          NOT NULL,
    weather_type INT              NOT NULL,
    revision     INT              NOT NULL DEFAULT 0
);

-- Memento pattern: the state of a reading before each correction in force, one row per revision.
CREATE TABLE IF NOT EXISTS reading_memento (
    reading_id   BIGINT                   NOT NULL REFERENCES reading (id),
    revision     INT                      NOT NULL,
    energy_wh    INT                      NOT NULL,
    ghi          DOUBLE PRECISION         NOT NULL,
    temperature  DOUBLE PRECISION         NOT NULL,
    is_sun       BOOLEAN                  NOT NULL,
    weather_type INT                      NOT NULL,
    changed_by   VARCHAR(50)              NOT NULL,
    changed_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (reading_id, revision)
);

-- The analyses of each period (all, a year like 2019, a month like 2019-06), computed once and stored as JSON.
CREATE TABLE IF NOT EXISTS analysis (
    period VARCHAR(7) PRIMARY KEY,
    result CLOB       NOT NULL
);

-- Users with the scrypt hash of their password (the salt is inside the hash) and their role.
CREATE TABLE IF NOT EXISTS app_user (
    username      VARCHAR(50)  PRIMARY KEY,
    password_hash VARCHAR(200) NOT NULL,
    role          VARCHAR(10)  NOT NULL
);

-- Idempotent Receiver: the write requests already executed, by user and request id.
CREATE TABLE IF NOT EXISTS processed_request (
    username   VARCHAR(50) NOT NULL,
    request_id VARCHAR(64) NOT NULL,
    reading_id BIGINT      NOT NULL,
    PRIMARY KEY (username, request_id)
);

-- The Merkle root of each day, PENDING until the transaction that anchors it on the blockchain is mined.
CREATE TABLE IF NOT EXISTS day_anchor (
    anchor_day DATE        PRIMARY KEY,
    root       CHAR(66)    NOT NULL,
    status     VARCHAR(10) NOT NULL,
    tx_hash    CHAR(66)
);
CREATE INDEX IF NOT EXISTS day_anchor_status ON day_anchor (status);
