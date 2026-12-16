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
