CREATE TABLE stock_transfers (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    source_branch_id UUID NOT NULL,
    destination_branch_id UUID NOT NULL,
    created_by UUID NOT NULL,
    request_key UUID NOT NULL,
    request_payload TEXT NOT NULL,
    reference VARCHAR(100),
    notes VARCHAR(2000),
    status VARCHAR(20) NOT NULL DEFAULT 'REQUESTED'
        CHECK (status IN ('REQUESTED','APPROVED','IN_TRANSIT','PARTIAL','RECEIVED','CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (source_branch_id <> destination_branch_id),
    UNIQUE (tenant_id,id),
    UNIQUE (tenant_id,request_key),
    FOREIGN KEY (tenant_id,source_branch_id) REFERENCES branches(tenant_id,id),
    FOREIGN KEY (tenant_id,destination_branch_id) REFERENCES branches(tenant_id,id),
    FOREIGN KEY (tenant_id,created_by) REFERENCES tenant_users(tenant_id,id)
);
CREATE INDEX idx_transfers_source ON stock_transfers(tenant_id,source_branch_id,created_at DESC);
CREATE INDEX idx_transfers_destination ON stock_transfers(tenant_id,destination_branch_id,created_at DESC);

CREATE TABLE stock_transfer_items (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    transfer_id UUID NOT NULL,
    product_id UUID NOT NULL,
    product_name VARCHAR(150) NOT NULL,
    sku VARCHAR(64) NOT NULL,
    quantity NUMERIC(14,3) NOT NULL CHECK (quantity > 0),
    received NUMERIC(14,3) NOT NULL DEFAULT 0 CHECK (received >= 0 AND received <= quantity),
    UNIQUE (tenant_id,transfer_id,product_id),
    FOREIGN KEY (tenant_id,transfer_id) REFERENCES stock_transfers(tenant_id,id),
    FOREIGN KEY (tenant_id,product_id) REFERENCES products(tenant_id,id)
);

CREATE TABLE stock_transfer_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    transfer_id UUID NOT NULL,
    request_key UUID NOT NULL,
    kind VARCHAR(20) NOT NULL CHECK (kind IN ('REQUESTED','APPROVED','DISPATCHED','RECEIVED','CANCELLED')),
    payload TEXT NOT NULL,
    notes VARCHAR(2000),
    line_count INTEGER NOT NULL DEFAULT 0 CHECK (line_count >= 0),
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id,request_key),
    FOREIGN KEY (tenant_id,transfer_id) REFERENCES stock_transfers(tenant_id,id),
    FOREIGN KEY (tenant_id,created_by) REFERENCES tenant_users(tenant_id,id)
);
CREATE INDEX idx_transfer_events_order ON stock_transfer_events(tenant_id,transfer_id,created_at);
