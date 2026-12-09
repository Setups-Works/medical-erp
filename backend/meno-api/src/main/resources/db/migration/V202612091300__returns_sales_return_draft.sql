-- returns: writing a sales return as a DRAFT against a posted sales invoice (RET-01, POS-12, /sales/returns/new).
-- A draft is a record only: no inventory_movement, no credit note, no posting, no GST recompute (each line is a
-- pro-rated snapshot of the sold line). Posting and exchange are NOT built; RET-09 (return without a bill) is not built
-- because its rule is unconfirmed.
-- The idempotency_key column and its unique index already exist (V202612082200), so no column is added.
-- Rules in this file are mine (Prakalya to confirm).

-- One line per sold line on a return (the same sales line twice would hide how much comes back in total).
create unique index ux_sales_return_line_sales_line on sales_return_line (return_id, sales_line_id)
    where sales_line_id is not null;

insert into permission (code, description) values
    ('returns.sales.manage', 'Write and cancel draft sales returns');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.sales.manage'),
    ('BRANCH_MANAGER', 'returns.sales.manage'),
    ('PHARMACIST', 'returns.sales.manage'),
    ('BILLING_OPERATOR', 'returns.sales.manage');
