CREATE TABLE push_devices (
    session_id VARCHAR(36) PRIMARY KEY REFERENCES auth_sessions(id) ON DELETE CASCADE,
    device_token VARCHAR(2048) UNIQUE NOT NULL,
    registration_id VARCHAR(36) NOT NULL
);
