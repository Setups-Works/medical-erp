-- approval: the stock adjustment and credit-limit override kinds of PLT-19, in the same inbox as purchase, discount and return.
-- STOCK_ADJUSTMENT: every adjustment waiting for a second person (INV-07) also appears here, and approving or rejecting it here does exactly what the adjustment page does (the ledger
-- moves in the same transaction); deciding it on the adjustment page closes the request here. No value rule (amount_based false): the request holds the units adjusted.
-- CREDIT_OVERRIDE: a counter person asks for ONE bill above a customer's credit limit; approving it grants the time-boxed override (PTY-34) for the amount asked. subject_id is the
-- customer the request is about; entity_id is the request's own id (each ask is its own).
alter table approval_request add column subject_id uuid;
create index ix_approval_request_subject on approval_request (tenant_id, approval_type, subject_id) where subject_id is not null;

insert into approval_type (code, label, entity_type, amount_based, sort_order) values
    ('STOCK_ADJUSTMENT', 'Stock adjustment', 'STOCK_ADJUSTMENT', false, 40),
    ('CREDIT_OVERRIDE', 'Credit limit override', 'CUSTOMER', false, 50);

insert into permission (code, description) values
    ('approval.credit.request', 'Ask a manager to let one bill go above a customer''s credit limit');
insert into role_permission (role, permission_code) values
    ('OWNER', 'approval.credit.request'), ('BRANCH_MANAGER', 'approval.credit.request'), ('ACCOUNTANT', 'approval.credit.request'),
    ('PHARMACIST', 'approval.credit.request'), ('BILLING_OPERATOR', 'approval.credit.request'), ('CASHIER', 'approval.credit.request');
-- Whoever writes a stock adjustment can see the answer to it in the inbox.
insert into role_permission (role, permission_code) values ('INVENTORY_MANAGER', 'approval.request.view') on conflict do nothing;
