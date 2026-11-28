CREATE TABLE measurements (
    id UUID PRIMARY KEY,
    device_id VARCHAR(80) NOT NULL CHECK (length(trim(device_id)) > 0),
    match_id VARCHAR(80) NOT NULL CHECK (length(trim(match_id)) > 0),
    home_team VARCHAR(80) NOT NULL CHECK (length(trim(home_team)) > 0),
    away_team VARCHAR(80) NOT NULL CHECK (length(trim(away_team)) > 0),
    sensor_position VARCHAR(20) NOT NULL CHECK (sensor_position IN ('HOME_STAND', 'AWAY_STAND')),
    sound_level DOUBLE PRECISION NOT NULL CHECK (sound_level BETWEEN 0 AND 140),
    measured_at TIMESTAMPTZ NOT NULL,
    CHECK (lower(trim(home_team)) <> lower(trim(away_team)))
);

CREATE INDEX measurements_time_idx ON measurements (measured_at DESC, id DESC);
CREATE INDEX measurements_match_time_idx ON measurements (match_id, measured_at DESC);
CREATE INDEX measurements_device_time_idx ON measurements (device_id, measured_at DESC);

-- Only a delivery reference is stored here. The publisher builds the analysis message from the measurement.
CREATE TABLE outbox (
    measurement_id UUID PRIMARY KEY REFERENCES measurements(id)
);
