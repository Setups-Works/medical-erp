-- returns: writing a purchase return as a DRAFT (RET-03, /purchase/returns/new). A draft is a record only: no stock
-- leaves, no debit note is raised and no GST is worked out (lines keep gst_rate and tax at 0, grand_total =
-- taxable_total). Posting is not built; it needs the stock ledger entry and the GST rules signed off.

alter table purchase_return add column idempotency_key uuid;
create unique index ux_purchase_return_idempotency on purchase_return (tenant_id, idempotency_key)
    where idempotency_key is not null;

-- PAGES.md: Purchase return is for OW BM IM.
insert into permission (code, description) values
    ('returns.purchase.manage', 'Write and cancel draft purchase returns');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.purchase.manage'),
    ('BRANCH_MANAGER', 'returns.purchase.manage'),
    ('INVENTORY_MANAGER', 'returns.purchase.manage');
