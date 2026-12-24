-- payment: Supplier payments (/finance/payments, ACC-02). A payment to a supplier, optionally allocated to posted
-- purchase invoices; what is not allocated stays "on account". A posted payment is never edited or deleted: only the
-- cheque clearing (RECORDED -> CLEARED) and the reversal (-> REVERSED, final) change it, and a trigger enforces that.
-- No vouchers or ledger accounts exist yet, so nothing is posted to accounting; the supplier ledger and outstanding
-- pages read these tables through payment.api. Rules marked "builder's" are not confirmed (Prakalya to confirm).
-- Money is numeric(18,4) like every other document.

-- The document number comes from a number series of this type (set up per branch and year on /admin/number-series).
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'PAY', 'Supplier payment', 12);

create table supplier_payment (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    doc_no           varchar(40)   not null,
    -- The supplier is a party of another module: a plain column, checked through party.api in the service.
    supplier_id      uuid          not null,
    payment_date     date          not null,
    amount           numeric(18,4) not null,
    -- The mode is a row of the payment_mode master (sales module); its label is copied so the document never changes.
    mode_code        varchar(10)   not null,
    mode_label       varchar(60)   not null,
    reference        varchar(200),
    cheque_no        varchar(40),
    cheque_date      date,
    cheque_bank      varchar(100),
    -- A post-dated cheque (PDC): the cheque is dated after the day it was handed over.
    is_pdc           boolean       generated always as (cheque_date is not null and cheque_date > payment_date) stored,
    status           varchar(10)   not null default 'RECORDED',
    cleared_at       timestamptz,
    cleared_by       uuid,
    reversed_at      timestamptz,
    reversed_by      uuid,
    reversal_reason  varchar(200),
    -- Replay protection for POST /supplier-payments: the same key by the same person returns this payment.
    idempotency_key  varchar(64),
    request_hash     varchar(64),
    created_at       timestamptz   not null,
    created_by       uuid          not null,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_supplier_payment_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_supplier_payment_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint ck_supplier_payment_status check (status in ('RECORDED', 'CLEARED', 'REVERSED')),
    constraint ck_supplier_payment_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_supplier_payment_amount check (amount > 0 and amount < 100000000000000),
    constraint ck_supplier_payment_mode check (mode_code ~ '^[A-Z0-9]{1,10}$' and length(btrim(mode_label)) between 1 and 60),
    constraint ck_supplier_payment_reference check (reference is null
        or (length(btrim(reference)) between 1 and 200 and reference !~ '[[:cntrl:]]')),
    -- The cheque is all three or none (like a doctor's registration number and council).
    constraint ck_supplier_payment_cheque check ((cheque_no is null) = (cheque_date is null)
        and (cheque_no is null) = (cheque_bank is null)),
    constraint ck_supplier_payment_cheque_text check (cheque_no is null
        or (length(btrim(cheque_no)) between 1 and 40 and cheque_no !~ '[[:cntrl:]]'
            and length(btrim(cheque_bank)) between 1 and 100 and cheque_bank !~ '[[:cntrl:]]')),
    -- Only a cheque is "cleared".
    constraint ck_supplier_payment_cleared check ((cleared_at is null) = (cleared_by is null)
        and (cleared_at is null or cheque_no is not null)
        and (status <> 'CLEARED' or cleared_at is not null)),
    constraint ck_supplier_payment_reversed check ((status = 'REVERSED') = (reversed_at is not null)
        and (reversed_at is null) = (reversed_by is null) and (reversed_at is null) = (reversal_reason is null)
        and (reversal_reason is null or (length(btrim(reversal_reason)) between 1 and 200
            and reversal_reason !~ '[[:cntrl:]]'))),
    constraint ck_supplier_payment_idempotency check ((idempotency_key is null) = (request_hash is null)
        and (idempotency_key is null or idempotency_key ~ '^[A-Za-z0-9._:-]{8,64}$')),
    constraint uq_supplier_payment_tenant_id unique (id, tenant_id),
    constraint uq_supplier_payment_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_supplier_payment_idempotency on supplier_payment (tenant_id, created_by, idempotency_key)
    where idempotency_key is not null;
create index ix_supplier_payment_supplier on supplier_payment (tenant_id, supplier_id, payment_date desc, id desc);
create index ix_supplier_payment_list on supplier_payment (tenant_id, payment_date desc, id desc);
create index ix_supplier_payment_status on supplier_payment (tenant_id, status, payment_date desc);

create table supplier_payment_allocation (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    payment_id    uuid          not null,
    doc_type      varchar(20)   not null default 'PURCHASE_INVOICE',
    -- A purchase invoice of another module: a plain column, checked through purchase.api in the service.
    invoice_id    uuid          not null,
    amount        numeric(18,4) not null,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint fk_supplier_payment_allocation_payment foreign key (payment_id, tenant_id)
        references supplier_payment (id, tenant_id),
    constraint ck_supplier_payment_allocation_type check (doc_type in ('PURCHASE_INVOICE')),
    constraint ck_supplier_payment_allocation_amount check (amount > 0 and amount < 100000000000000),
    -- One line per invoice: two lines for the same bill would hide a mistake.
    constraint uq_supplier_payment_allocation unique (payment_id, invoice_id)
);
create index ix_supplier_payment_allocation_payment on supplier_payment_allocation (tenant_id, payment_id);
create index ix_supplier_payment_allocation_invoice on supplier_payment_allocation (tenant_id, invoice_id);

-- Allocations are written with the payment and never change.
create function supplier_payment_allocation_guard() returns trigger language plpgsql as $$
begin
    raise exception 'a supplier payment allocation is never edited or deleted: reverse the payment instead'
        using errcode = 'check_violation';
end $$;
create trigger trg_supplier_payment_allocation_guard before update or delete on supplier_payment_allocation
    for each row execute function supplier_payment_allocation_guard();

-- Allocated total never exceeds the payment amount (the rest is on account). Deferred to commit, so every line of one
-- payment is in before the sum is read.
create function supplier_payment_allocation_total() returns trigger language plpgsql as $$
declare
    paid numeric(18,4);
    allocated numeric(18,4);
begin
    select amount into paid from supplier_payment where id = new.payment_id and tenant_id = new.tenant_id;
    select coalesce(sum(amount), 0) into allocated from supplier_payment_allocation
     where payment_id = new.payment_id and tenant_id = new.tenant_id;
    if allocated > paid then
        raise exception 'the allocations of a supplier payment cannot exceed its amount' using errcode = 'check_violation';
    end if;
    return null;
end $$;
create constraint trigger trg_supplier_payment_allocation_total after insert on supplier_payment_allocation
    deferrable initially deferred for each row execute function supplier_payment_allocation_total();

-- A bill is never paid beyond its own total by payments that still count (defence in depth: the service checks the
-- open amount, which is stricter because it also counts debit notes).
create function supplier_payment_allocation_invoice_cap() returns trigger language plpgsql as $$
declare
    bill numeric(18,4);
    allocated numeric(18,4);
begin
    select grand_total into bill from purchase_invoice where id = new.invoice_id and tenant_id = new.tenant_id;
    if bill is null then
        raise exception 'the purchase invoice does not exist' using errcode = 'check_violation';
    end if;
    select coalesce(sum(a.amount), 0) into allocated
      from supplier_payment_allocation a
      join supplier_payment p on p.id = a.payment_id and p.tenant_id = a.tenant_id
     where a.invoice_id = new.invoice_id and a.tenant_id = new.tenant_id and p.status <> 'REVERSED';
    if allocated > bill then
        raise exception 'payments allocated to a purchase invoice cannot exceed its total' using errcode = 'check_violation';
    end if;
    return null;
end $$;
create constraint trigger trg_supplier_payment_allocation_invoice_cap after insert on supplier_payment_allocation
    deferrable initially deferred for each row execute function supplier_payment_allocation_invoice_cap();

-- A recorded payment never changes what it says. Only clearing a cheque and reversing may touch it, one way only.
create function supplier_payment_guard() returns trigger language plpgsql as $$
begin
    if tg_op = 'DELETE' then
        raise exception 'a supplier payment is never deleted: reverse it' using errcode = 'check_violation';
    end if;
    if old.status = 'REVERSED' then
        raise exception 'a reversed supplier payment is final' using errcode = 'check_violation';
    end if;
    if new.id <> old.id or new.tenant_id <> old.tenant_id or new.branch_id <> old.branch_id or new.fy_id <> old.fy_id
       or new.doc_no <> old.doc_no or new.supplier_id <> old.supplier_id or new.payment_date <> old.payment_date
       or new.amount <> old.amount or new.mode_code <> old.mode_code or new.mode_label <> old.mode_label
       or new.reference is distinct from old.reference or new.cheque_no is distinct from old.cheque_no
       or new.cheque_date is distinct from old.cheque_date or new.cheque_bank is distinct from old.cheque_bank
       or new.created_by <> old.created_by or new.created_at <> old.created_at
       or new.idempotency_key is distinct from old.idempotency_key or new.request_hash is distinct from old.request_hash then
        raise exception 'what a supplier payment says cannot be edited: reverse it and record it again'
            using errcode = 'check_violation';
    end if;
    -- One way only: recorded -> cleared, recorded -> reversed, cleared -> reversed.
    if not ((old.status = 'RECORDED' and new.status in ('CLEARED', 'REVERSED'))
            or (old.status = 'CLEARED' and new.status = 'REVERSED')) then
        raise exception 'a supplier payment can only be marked cleared or reversed, once' using errcode = 'check_violation';
    end if;
    if old.cleared_at is not null and new.cleared_at is distinct from old.cleared_at then
        raise exception 'the clearing date cannot be changed' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_supplier_payment_guard before update or delete on supplier_payment
    for each row execute function supplier_payment_guard();

alter table supplier_payment enable row level security;
create policy tenant_isolation on supplier_payment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table supplier_payment_allocation enable row level security;
create policy tenant_isolation on supplier_payment_allocation using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Permissions (ADR-0014). PAGES.md: roles OW AC. Manage = record, mark a cheque cleared and reverse.
insert into permission (code, description) values
    ('payment.supplier.view', 'See payments made to suppliers'),
    ('payment.supplier.manage', 'Record payments to suppliers, mark cheques cleared and reverse a payment');
insert into role_permission (role, permission_code) values
    ('OWNER', 'payment.supplier.view'),
    ('ACCOUNTANT', 'payment.supplier.view'),
    ('OWNER', 'payment.supplier.manage'),
    ('ACCOUNTANT', 'payment.supplier.manage');
