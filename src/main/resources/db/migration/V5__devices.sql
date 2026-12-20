ALTER TABLE auth_sessions ADD COLUMN device_label VARCHAR(96) NOT NULL DEFAULT 'Unknown device';
ALTER TABLE auth_sessions ADD COLUMN last_seen BIGINT NOT NULL DEFAULT 0;
CREATE INDEX ix_user_sessions ON auth_sessions(user_id,expires_at);
