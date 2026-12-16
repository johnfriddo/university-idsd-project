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
