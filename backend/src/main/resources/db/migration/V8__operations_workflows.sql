CREATE TABLE purchase_orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    po_number VARCHAR(50) NOT NULL UNIQUE,
    supplier_id UUID NOT NULL REFERENCES suppliers(id) ON DELETE RESTRICT,
    warehouse_id UUID NOT NULL REFERENCES warehouses(id) ON DELETE RESTRICT,
    status VARCHAR(25) NOT NULL DEFAULT 'ORDERED' CHECK (status IN ('ORDERED','PARTIALLY_RECEIVED','RECEIVED','CANCELLED')),
    notes TEXT,
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    ordered_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE purchase_order_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    purchase_order_id UUID NOT NULL REFERENCES purchase_orders(id) ON DELETE RESTRICT,
    product_id UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    zone_id UUID NOT NULL REFERENCES warehouse_zones(id) ON DELETE RESTRICT,
    ordered_quantity NUMERIC(18,3) NOT NULL CHECK (ordered_quantity > 0),
    received_quantity NUMERIC(18,3) NOT NULL DEFAULT 0 CHECK (received_quantity >= 0),
    unit_cost NUMERIC(19,4) NOT NULL CHECK (unit_cost >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (received_quantity <= ordered_quantity)
);

CREATE TABLE inventory_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    warehouse_id UUID NOT NULL REFERENCES warehouses(id) ON DELETE RESTRICT,
    zone_id UUID NOT NULL REFERENCES warehouse_zones(id) ON DELETE RESTRICT,
    product_id UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    purchase_order_item_id UUID REFERENCES purchase_order_items(id) ON DELETE RESTRICT,
    batch_number VARCHAR(100) NOT NULL,
    expiry_date DATE,
    received_quantity NUMERIC(18,3) NOT NULL CHECK (received_quantity > 0),
    current_quantity NUMERIC(18,3) NOT NULL CHECK (current_quantity >= 0),
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    received_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_purchase_orders_status_ordered ON purchase_orders(status, ordered_at DESC);
CREATE INDEX ix_purchase_order_items_order ON purchase_order_items(purchase_order_id);
CREATE INDEX ix_inventory_batches_expiry ON inventory_batches(expiry_date, current_quantity);
CREATE INDEX ix_inventory_batches_product_location ON inventory_batches(product_id, warehouse_id, zone_id);

ALTER TABLE inventory_batches ADD COLUMN receipt_request_id UUID UNIQUE;
ALTER TABLE inventory_batches ADD CONSTRAINT batch_quantity_bound CHECK(current_quantity <= received_quantity);
ALTER TABLE inventory_batches ADD CONSTRAINT batch_zone_warehouse FOREIGN KEY(zone_id,warehouse_id) REFERENCES warehouse_zones(id,warehouse_id);
ALTER TABLE stock_count_items ADD COLUMN inventory_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE stock_count_items ADD CONSTRAINT physical_quantity_nonnegative CHECK(physical_quantity IS NULL OR physical_quantity >= 0);
ALTER TABLE inventory_transactions DROP CONSTRAINT inventory_transactions_quantity_delta_check;
ALTER TABLE inventory_transactions ADD CONSTRAINT inventory_transaction_delta CHECK (
    quantity_delta <> 0 OR transaction_type IN ('TRANSFER_RESERVE','TRANSFER_RELEASE')
);

CREATE TABLE transfer_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    transfer_id UUID NOT NULL REFERENCES stock_transfers(id),
    product_id UUID NOT NULL REFERENCES products(id),
    batch_number VARCHAR(100) NOT NULL,
    expiry_date DATE,
    quantity NUMERIC(18,3) NOT NULL CHECK(quantity > 0)
);
CREATE INDEX ix_transfer_batches_transfer ON transfer_batches(transfer_id,product_id);
