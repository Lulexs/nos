CREATE TABLE analyses (
    measurement_id UUID PRIMARY KEY,
    device_id VARCHAR(80) NOT NULL CHECK (length(trim(device_id)) > 0),
    match_id VARCHAR(80) NOT NULL CHECK (length(trim(match_id)) > 0),
    home_team VARCHAR(80) NOT NULL CHECK (length(trim(home_team)) > 0),
    away_team VARCHAR(80) NOT NULL CHECK (length(trim(away_team)) > 0),
    sensor_position VARCHAR(20) NOT NULL CHECK (sensor_position IN ('HOME_STAND', 'AWAY_STAND')),
    sound_level DOUBLE PRECISION NOT NULL CHECK (sound_level BETWEEN 0 AND 140),
    measured_at TIMESTAMPTZ NOT NULL,
    event_type VARCHAR(20) NOT NULL CHECK (event_type IN ('HOME_GOAL', 'AWAY_GOAL', 'HOME_CORNER', 'AWAY_CORNER', 'NORMAL_PLAY')),
    explanation VARCHAR(200) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (lower(trim(home_team)) <> lower(trim(away_team)))
);

CREATE INDEX analyses_time_idx ON analyses (measured_at DESC, measurement_id DESC);
CREATE INDEX analyses_match_time_idx ON analyses (match_id, measured_at DESC);
CREATE INDEX analyses_device_time_idx ON analyses (device_id, measured_at DESC);
