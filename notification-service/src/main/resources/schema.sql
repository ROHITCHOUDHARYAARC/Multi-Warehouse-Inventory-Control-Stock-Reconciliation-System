CREATE TABLE IF NOT EXISTS inventory_event_projection (
    event_id UUID PRIMARY KEY,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    operation VARCHAR(80) NOT NULL,
    warehouse_id UUID NOT NULL,
    zone_id UUID,
    product_id UUID NOT NULL,
    available_quantity NUMERIC NOT NULL,
    requires_attention BOOLEAN NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
