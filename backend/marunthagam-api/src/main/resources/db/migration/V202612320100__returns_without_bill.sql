-- Returns without the bill (RET-09, RESEARCHED_ANSWERS R-42). Off until the shop turns it on.
-- A GST credit note must name the invoice it corrects (CGST Rules, rule 53(1A)(g)), so such a return never carries GST.
alter table sales_return
    add column no_bill boolean not null default false,
    add constraint ck_sales_return_no_bill check (not no_bill or (sales_invoice_id is null and customer_name is not null
        and cgst_total = 0 and sgst_total = 0 and igst_total = 0 and cess_total = 0));

create index ix_sales_line_batch on sales_line (tenant_id, batch_id) where batch_id is not null;
create index ix_sales_return_line_batch on sales_return_line (tenant_id, batch_id) where batch_id is not null;

insert into permission (code, description) values
    ('returns.sales.nobill', 'Approve and post a sales return without the bill');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.sales.nobill'),
    ('BRANCH_MANAGER', 'returns.sales.nobill');

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code, pattern) values
    ('returns.no_bill_allowed', 'BOOLEAN', null, 'false', null, null, 60,
     'Take back medicines without the bill', 'Off: a return needs its bill. On: only sealed, unexpired medicines that need no prescription and no cold storage, sold by the branch in the days below. A manager posts it. GST already paid on the sale can''t be claimed back without the bill.', 'RETURNS', null),
    ('returns.no_bill_days', 'INTEGER', null, '7', 1, 90, 61,
     'Without the bill: sold in the last (days)', 'A medicine the branch has not sold in these days is not taken back without its bill.', 'RETURNS', null);
