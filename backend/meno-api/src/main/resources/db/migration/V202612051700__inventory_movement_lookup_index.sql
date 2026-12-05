-- inventory: the stock movement history (INV-02 / RPT-04) lists a tenant's movements newest first inside a date range.
-- The existing indexes lead with (tenant_id, batch_id) or (tenant_id, branch_id), so a tenant-wide, date-ranged list
-- would sort the whole tenant's ledger. This one serves the range filter and the ordering. No column or rule changes.
create index ix_inventory_movement_tenant_time on inventory_movement (tenant_id, occurred_at desc, id desc);
