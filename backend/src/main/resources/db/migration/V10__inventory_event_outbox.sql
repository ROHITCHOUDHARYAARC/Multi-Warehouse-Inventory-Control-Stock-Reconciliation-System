CREATE TABLE inventory_event_outbox (
    event_id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ
);
CREATE INDEX ix_inventory_event_outbox_pending
    ON inventory_event_outbox (created_at, event_id) WHERE published_at IS NULL;
