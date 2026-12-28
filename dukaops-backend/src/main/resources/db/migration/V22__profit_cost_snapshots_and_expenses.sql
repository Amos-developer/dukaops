ALTER TABLE sales_order_items ADD COLUMN unit_cost NUMERIC(12,2);
ALTER TABLE sales_order_items ADD COLUMN cost_total NUMERIC(26,2);
ALTER TABLE sales_order_items ADD CONSTRAINT chk_sale_item_cost_snapshot CHECK (
    (unit_cost IS NULL AND cost_total IS NULL) OR
    (unit_cost IS NOT NULL AND cost_total IS NOT NULL AND unit_cost>=0 AND cost_total>=0
        AND cost_total=round(quantity*unit_cost,2))
);
-- Historical costs are unknown: never backfill them from today's product cost.
CREATE FUNCTION protect_recorded_sale_cost() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.unit_cost IS NOT NULL AND
        (NEW.unit_cost IS DISTINCT FROM OLD.unit_cost OR NEW.cost_total IS DISTINCT FROM OLD.cost_total) THEN
        RAISE EXCEPTION 'Recorded sale costs cannot be changed' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_recorded_sale_cost BEFORE UPDATE OF unit_cost,cost_total ON sales_order_items
    FOR EACH ROW EXECUTE FUNCTION protect_recorded_sale_cost();

CREATE TABLE branch_expenses (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    branch_id UUID NOT NULL,
    request_key UUID NOT NULL,
    request_payload TEXT NOT NULL,
    incurred_on DATE NOT NULL,
    category VARCHAR(20) NOT NULL CHECK (category IN ('RENT','SALARIES','TRANSPORT','UTILITIES','OTHER')),
    description VARCHAR(500) NOT NULL CHECK (length(trim(description))>0),
    reference VARCHAR(100),
    amount NUMERIC(14,2) NOT NULL CHECK (amount>0),
    status VARCHAR(20) NOT NULL DEFAULT 'RECORDED' CHECK (status IN ('RECORDED','VOIDED')),
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    voided_by UUID,
    voided_at TIMESTAMPTZ,
    void_reason VARCHAR(500),
    UNIQUE (tenant_id,request_key),
    FOREIGN KEY (tenant_id,branch_id) REFERENCES branches(tenant_id,id),
    FOREIGN KEY (tenant_id,created_by) REFERENCES tenant_users(tenant_id,id),
    FOREIGN KEY (tenant_id,voided_by) REFERENCES tenant_users(tenant_id,id),
    CHECK ((status='RECORDED' AND voided_by IS NULL AND voided_at IS NULL AND void_reason IS NULL) OR
           (status='VOIDED' AND voided_by IS NOT NULL AND voided_at IS NOT NULL AND length(trim(void_reason))>=3))
);
CREATE INDEX idx_expenses_branch_date ON branch_expenses(tenant_id,branch_id,incurred_on);
