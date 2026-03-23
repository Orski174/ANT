-- ============================================================
-- Network Cell Analyzer – PostgreSQL schema
-- ============================================================

-- Enable extensions
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ── network_types ────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS network_types (
    id   SERIAL PRIMARY KEY,
    name VARCHAR(16) NOT NULL UNIQUE   -- "2G", "3G", "4G"
);

-- Seed common network types
INSERT INTO network_types (name) VALUES ('2G'), ('3G'), ('4G')
    ON CONFLICT DO NOTHING;

-- ── operators ────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS operators (
    id      SERIAL PRIMARY KEY,
    name    VARCHAR(128) NOT NULL,
    mcc_mnc VARCHAR(16)  UNIQUE        -- MCC+MNC code, nullable
);

CREATE INDEX IF NOT EXISTS idx_operators_mcc_mnc ON operators (mcc_mnc);

-- ── devices ──────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS devices (
    id         SERIAL PRIMARY KEY,
    device_id  VARCHAR(64)  NOT NULL UNIQUE,
    model      VARCHAR(128),
    last_ip    VARCHAR(45),             -- supports IPv6
    last_seen  TIMESTAMP,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_devices_device_id ON devices (device_id);

-- ── measurements ─────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS measurements (
    id                BIGSERIAL PRIMARY KEY,
    device_id         INTEGER   NOT NULL REFERENCES devices(id)      ON DELETE CASCADE,
    operator_id       INTEGER            REFERENCES operators(id)     ON DELETE SET NULL,
    network_type_id   INTEGER            REFERENCES network_types(id) ON DELETE SET NULL,

    signal_power_dbm  REAL,
    snr_db            REAL,
    frequency_band    VARCHAR(32),
    cell_id           VARCHAR(64),

    measured_at       TIMESTAMP NOT NULL,  -- device-reported time
    received_at       TIMESTAMP NOT NULL DEFAULT NOW()
);

-- Indexes for time-series queries
CREATE INDEX IF NOT EXISTS idx_measurements_measured_at
    ON measurements (measured_at);

CREATE INDEX IF NOT EXISTS idx_measurements_device_measured_at
    ON measurements (device_id, measured_at);

CREATE INDEX IF NOT EXISTS idx_measurements_operator_id
    ON measurements (operator_id);

CREATE INDEX IF NOT EXISTS idx_measurements_network_type_id
    ON measurements (network_type_id);
