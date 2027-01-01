-- TV2 quote ledger and TV3 immutable delivery snapshot. Legacy orders stay NULL.
ALTER TABLE orders ADD COLUMN delivery_snapshot jsonb;
ALTER TABLE orders ADD CONSTRAINT order_delivery_snapshot_consistent CHECK (
    delivery_snapshot IS NULL OR (
        jsonb_typeof(delivery_snapshot) = 'object'
        AND delivery_snapshot ? 'method' AND delivery_snapshot->>'method' IN ('PICKUP','STANDARD','EXPRESS')
        AND delivery_snapshot ? 'fee' AND (delivery_snapshot->>'fee')::bigint = shipping_fee
        AND delivery_snapshot ? 'destinationAddress' AND delivery_snapshot->>'destinationAddress' = shipping_address
    )
);
CREATE TABLE checkout_quotes (
    id uuid PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES users,
    payload jsonb NOT NULL CHECK (jsonb_typeof(payload)='object'),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at > created_at),
    order_id bigint UNIQUE REFERENCES orders
);
CREATE INDEX checkout_quotes_owner ON checkout_quotes(user_id,id);
CREATE INDEX checkout_quotes_expiry ON checkout_quotes(expires_at) WHERE order_id IS NULL;
