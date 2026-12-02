CREATE TABLE statement_snapshots (
    id uuid PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    user_id bigint NOT NULL,
    payload text NOT NULL,
    expires_at timestamptz NOT NULL,
    FOREIGN KEY(farm_id,user_id) REFERENCES users(farm_id,id)
);
CREATE INDEX statement_snapshots_expiry ON statement_snapshots(expires_at);
