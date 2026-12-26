CREATE TABLE password_reset_requests (
    user_id BIGINT PRIMARY KEY REFERENCES users(id),
    request_id UUID NOT NULL,
    otp_hash TEXT,
    otp_expires_at TIMESTAMPTZ,
    failed_attempts SMALLINT NOT NULL CHECK (failed_attempts BETWEEN 0 AND 5),
    reset_token_hash TEXT UNIQUE,
    reset_expires_at TIMESTAMPTZ,
    last_sent_at TIMESTAMPTZ NOT NULL,
    send_count SMALLINT NOT NULL CHECK (send_count BETWEEN 1 AND 5),
    window_started_at TIMESTAMPTZ NOT NULL,
    CHECK ((otp_hash IS NULL) = (otp_expires_at IS NULL)),
    CHECK ((reset_token_hash IS NULL) = (reset_expires_at IS NULL)),
    CHECK (otp_hash IS NULL OR (reset_token_hash IS NULL AND failed_attempts < 5)),
    CHECK (window_started_at <= last_sent_at)
);
