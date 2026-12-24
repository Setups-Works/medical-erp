-- purchase: entering, posting and reversing a purchase invoice (/purchase/invoices/new, PUR-02, PUR-05, PUR-07, PUR-08,
-- PRC-01). Batch prices: MRP, PTR, PTS, purchase rate and selling rate are per pack; stock and landed cost are per base
-- unit (CALCULATIONS.md section 9).
-- ⚠ Researched (RESEARCHED_ANSWERS R-53, awaiting sign-off): a supplier who is unregistered or a composition taxpayer
-- may not collect GST, so their lines carry none. Which registration types may is data.

alter table party_registration_type add column can_charge_tax boolean not null default true;
update party_registration_type set can_charge_tax = false where code in ('COMPOSITION', 'UNREGISTERED');

alter table batch
    add column pts          numeric(18,4),
    add column selling_rate numeric(18,4),
    add constraint ck_batch_trade_prices check ((pts is null or (pts >= 0 and pts < 10000000000))
        and (selling_rate is null or (selling_rate >= 0 and selling_rate <= mrp)));

alter table purchase_invoice
    add column notes           varchar(500),
    add column idempotency_key uuid,
    add column reversed_at     timestamptz,
    add column reverse_reason  varchar(200),
    -- A reversal time only ever sits on a reversed invoice (older reversed rows may have none).
    add constraint ck_purchase_invoice_reversed check (reversed_at is null or status = 'REVERSED');
create unique index ux_purchase_invoice_idempotency
    on purchase_invoice (tenant_id, created_by, idempotency_key) where idempotency_key is not null;

alter table purchase_line
    add column batch_no     varchar(40),
    add column expiry_date  date,
    add column ptr          numeric(18,4),
    add column pts          numeric(18,4),
    add column selling_rate numeric(18,4),
    add column scheme_pct   numeric(7,4) not null default 0,
    add column batch_id     uuid references batch (id),
    add constraint ck_purchase_line_scheme check (scheme_pct between 0 and 100),
    add constraint ck_purchase_line_batch_no check (batch_no is null or length(btrim(batch_no)) between 1 and 40),
    add constraint ck_purchase_line_trade_prices check ((ptr is null or ptr >= 0) and (pts is null or pts >= 0)
        and (selling_rate is null or (selling_rate >= 0 and (mrp is null or selling_rate <= mrp))));

insert into permission (code, description) values
    ('purchase.invoice.create', 'Enter purchase invoices'),
    ('purchase.invoice.post', 'Post a purchase invoice into stock'),
    ('purchase.invoice.reverse', 'Reverse a posted purchase invoice');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.invoice.create'), ('OWNER', 'purchase.invoice.post'), ('OWNER', 'purchase.invoice.reverse'),
    ('BRANCH_MANAGER', 'purchase.invoice.create'), ('BRANCH_MANAGER', 'purchase.invoice.post'),
    ('BRANCH_MANAGER', 'purchase.invoice.reverse'),
    ('INVENTORY_MANAGER', 'purchase.invoice.create'), ('INVENTORY_MANAGER', 'purchase.invoice.post');
