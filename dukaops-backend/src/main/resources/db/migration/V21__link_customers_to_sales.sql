ALTER TABLE sales_orders ADD COLUMN customer_id UUID;
ALTER TABLE sales_orders ADD COLUMN checkout_request TEXT;
ALTER TABLE sales_orders ADD CONSTRAINT fk_sales_orders_customer
    FOREIGN KEY (tenant_id, customer_id) REFERENCES customers(tenant_id, id);
CREATE INDEX idx_sales_orders_customer_date
    ON sales_orders(tenant_id, customer_id, created_at DESC) WHERE customer_id IS NOT NULL;

-- Existing name/phone snapshots stay unlinked until a customer is explicitly chosen.
