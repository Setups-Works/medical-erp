-- Invoice raised from delivery challans (DOC-01, WHS-02): a challan remembers the invoice that billed it, so the goods it
-- carried can't be billed twice. One invoice may bill several challans of one order. A challan whose invoice was
-- cancelled while still a draft may be billed again (the service reads the invoice's status).
alter table delivery_challan
    add column sales_invoice_id uuid,
    add column invoiced_at timestamptz,
    add constraint fk_delivery_challan_invoice foreign key (sales_invoice_id, tenant_id) references sales_invoice (id, tenant_id),
    add constraint ck_delivery_challan_invoiced check ((sales_invoice_id is null) = (invoiced_at is null)),
    -- Only goods that have left are billed from a challan.
    add constraint ck_delivery_challan_invoice_status check (sales_invoice_id is null or status in ('DISPATCHED', 'DELIVERED'));

create index ix_delivery_challan_invoice on delivery_challan (tenant_id, sales_invoice_id) where sales_invoice_id is not null;
