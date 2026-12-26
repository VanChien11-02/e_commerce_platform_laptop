CREATE TABLE auth_refresh_history (
    token_hash text PRIMARY KEY,
    session_id uuid NOT NULL REFERENCES auth_sessions(id)
);

CREATE INDEX auth_refresh_history_by_session ON auth_refresh_history(session_id);
