ALTER TABLE production_orders ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE production_operations ADD COLUMN version bigint NOT NULL DEFAULT 0;
CREATE TABLE outbox_events (
    id uuid PRIMARY KEY,
    type varchar(60) NOT NULL,
    aggregate_id uuid NOT NULL,
    payload text,
    status varchar(12) NOT NULL DEFAULT 'PENDING',
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamp with time zone NOT NULL,
    last_error text,
    dedup_key varchar(160),
    created_at timestamp with time zone NOT NULL,
    sent_at timestamp with time zone
);
CREATE INDEX idx_outbox_due ON outbox_events (status, next_attempt_at);
CREATE INDEX idx_outbox_dedup ON outbox_events (dedup_key);
