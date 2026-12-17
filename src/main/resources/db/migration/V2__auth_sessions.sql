-- Users may be created by Hibernate after Flyway on an empty development DB.
CREATE TABLE auth_sessions (
    id VARCHAR(36) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_session_expiry ON auth_sessions(expires_at);
CREATE TABLE refresh_tokens (
    digest VARCHAR(64) PRIMARY KEY,
    session_id VARCHAR(36) NOT NULL REFERENCES auth_sessions(id) ON DELETE CASCADE,
    consumed BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_refresh_session ON refresh_tokens(session_id);
