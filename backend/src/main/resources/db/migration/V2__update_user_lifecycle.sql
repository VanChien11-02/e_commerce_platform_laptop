ALTER TABLE users ADD COLUMN deleted_at timestamptz;

-- V1 did not record when an account was disabled.
DO $$
DECLARE
    total_before bigint;
    disabled_before bigint;
    converted bigint;
BEGIN
    SELECT count(*), count(*) FILTER (WHERE NOT active)
      INTO total_before, disabled_before
      FROM users;

    UPDATE users SET deleted_at = CURRENT_TIMESTAMP WHERE NOT active;
    GET DIAGNOSTICS converted = ROW_COUNT;

    IF converted <> disabled_before OR (SELECT count(*) FROM users) <> total_before
       OR EXISTS (SELECT FROM users WHERE active <> (deleted_at IS NULL)) THEN
        RAISE EXCEPTION 'User lifecycle migration verification failed';
    END IF;
END;
$$;

ALTER TABLE users DROP COLUMN active;
