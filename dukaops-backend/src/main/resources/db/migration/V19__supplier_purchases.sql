ALTER TABLE suppliers ADD CONSTRAINT uq_suppliers_tenant_id UNIQUE (tenant_id, id);

CREATE TABLE purchase_orders (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    supplier_id UUID NOT NULL,
    branch_id UUID NOT NULL,
    created_by UUID NOT NULL,
    request_key UUID NOT NULL,
    request_payload TEXT NOT NULL,
    reference VARCHAR(100),
    notes VARCHAR(2000),
    due_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'ORDERED'
        CHECK (status IN ('ORDERED', 'PARTIAL', 'RECEIVED', 'CANCELLED')),
    total NUMERIC(18,2) NOT NULL CHECK (total >= 0),
    paid NUMERIC(18,2) NOT NULL DEFAULT 0 CHECK (paid >= 0 AND paid <= total),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, id),
    UNIQUE (tenant_id, request_key),
    FOREIGN KEY (tenant_id, supplier_id) REFERENCES suppliers(tenant_id, id),
    FOREIGN KEY (tenant_id, branch_id) REFERENCES branches(tenant_id, id),
    FOREIGN KEY (tenant_id, created_by) REFERENCES tenant_users(tenant_id, id)
);
CREATE INDEX idx_purchases_branch ON purchase_orders(tenant_id, branch_id, created_at DESC);

CREATE TABLE purchase_items (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    purchase_id UUID NOT NULL,
    product_id UUID NOT NULL,
    product_name VARCHAR(150) NOT NULL,
    sku VARCHAR(64) NOT NULL,
    quantity NUMERIC(12,3) NOT NULL CHECK (quantity > 0),
    received NUMERIC(12,3) NOT NULL DEFAULT 0 CHECK (received >= 0 AND received <= quantity),
    unit_cost NUMERIC(12,2) NOT NULL CHECK (unit_cost >= 0),
    line_total NUMERIC(18,2) NOT NULL CHECK (line_total >= 0),
    UNIQUE (tenant_id, purchase_id, product_id),
    FOREIGN KEY (tenant_id, purchase_id) REFERENCES purchase_orders(tenant_id, id),
    FOREIGN KEY (tenant_id, product_id) REFERENCES products(tenant_id, id)
);

-- Every receipt/payment retains its actor, payload and retry key in the same transaction.
CREATE TABLE purchase_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    purchase_id UUID NOT NULL,
    request_key UUID NOT NULL,
    kind VARCHAR(20) NOT NULL CHECK (kind IN ('RECEIPT', 'PAYMENT')),
    payload TEXT NOT NULL,
    amount NUMERIC(18,2),
    method VARCHAR(20) CHECK (method IN ('CASH', 'MOBILE_MONEY', 'BANK')),
    reference VARCHAR(100),
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, request_key),
    FOREIGN KEY (tenant_id, purchase_id) REFERENCES purchase_orders(tenant_id, id),
    FOREIGN KEY (tenant_id, created_by) REFERENCES tenant_users(tenant_id, id)
);
CREATE INDEX idx_purchase_events_order ON purchase_events(tenant_id, purchase_id, created_at);
