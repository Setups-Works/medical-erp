-- payment: Customer receipts (/finance/receipts?type=collection, ACC-01). Money received from a customer, optionally
-- allocated to posted sales invoices; what is not allocated stays "on account" and clears the oldest invoices. The twin
-- of supplier_payment: never edited or deleted, only a cheque clearing or a reversal (final) changes it.
-- Money paid at the counter is on the bill itself and is not repeated here.

-- The document number comes from a number series of this type (set up per branch and year on /admin/number-series).
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'RCT', 'Customer receipt', 13);

create table customer_receipt (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    doc_no           varchar(40)   not null,
    -- The customer is a party of another module: a plain column, checked through party.api in the service.
    customer_id      uuid          not null,
    receipt_date     date          not null,
    amount           numeric(18,4) not null,
    -- The mode is a row of the payment_mode master (sales module); its label is copied so the document never changes.
    mode_code        varchar(10)   not null,
    mode_label       varchar(60)   not null,
    reference        varchar(200),
    cheque_no        varchar(40),
    cheque_date      date,
    cheque_bank      varchar(100),
    -- A post-dated cheque (PDC): the cheque is dated after the day it was handed over.
    is_pdc           boolean       generated always as (cheque_date is not null and cheque_date > receipt_date) stored,
    status           varchar(10)   not null default 'RECORDED',
    cleared_at       timestamptz,
    cleared_by       uuid,
    reversed_at      timestamptz,
    reversed_by      uuid,
    reversal_reason  varchar(200),
    -- Replay protection for POST /customer-receipts: the same key by the same person returns this payment.
    idempotency_key  varchar(64),
    request_hash     varchar(64),
    created_at       timestamptz   not null,
    created_by       uuid          not null,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_customer_receipt_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_customer_receipt_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint ck_customer_receipt_status check (status in ('RECORDED', 'CLEARED', 'REVERSED')),
    constraint ck_customer_receipt_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_customer_receipt_amount check (amount > 0 and amount < 100000000000000),
    constraint ck_customer_receipt_mode check (mode_code ~ '^[A-Z0-9]{1,10}$' and length(btrim(mode_label)) between 1 and 60),
    constraint ck_customer_receipt_reference check (reference is null
        or (length(btrim(reference)) between 1 and 200 and reference !~ '[[:cntrl:]]')),
    -- The cheque is all three or none (like a doctor's registration number and council).
    constraint ck_customer_receipt_cheque check ((cheque_no is null) = (cheque_date is null)
        and (cheque_no is null) = (cheque_bank is null)),
    constraint ck_customer_receipt_cheque_text check (cheque_no is null
        or (length(btrim(cheque_no)) between 1 and 40 and cheque_no !~ '[[:cntrl:]]'
            and length(btrim(cheque_bank)) between 1 and 100 and cheque_bank !~ '[[:cntrl:]]')),
    -- Only a cheque is "cleared".
    constraint ck_customer_receipt_cleared check ((cleared_at is null) = (cleared_by is null)
        and (cleared_at is null or cheque_no is not null)
        and (status <> 'CLEARED' or cleared_at is not null)),
    constraint ck_customer_receipt_reversed check ((status = 'REVERSED') = (reversed_at is not null)
        and (reversed_at is null) = (reversed_by is null) and (reversed_at is null) = (reversal_reason is null)
        and (reversal_reason is null or (length(btrim(reversal_reason)) between 1 and 200
            and reversal_reason !~ '[[:cntrl:]]'))),
    constraint ck_customer_receipt_idempotency check ((idempotency_key is null) = (request_hash is null)
        and (idempotency_key is null or idempotency_key ~ '^[A-Za-z0-9._:-]{8,64}$')),
    constraint uq_customer_receipt_tenant_id unique (id, tenant_id),
    constraint uq_customer_receipt_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_customer_receipt_idempotency on customer_receipt (tenant_id, created_by, idempotency_key)
    where idempotency_key is not null;
create index ix_customer_receipt_customer on customer_receipt (tenant_id, customer_id, receipt_date desc, id desc);
create index ix_customer_receipt_list on customer_receipt (tenant_id, receipt_date desc, id desc);
create index ix_customer_receipt_status on customer_receipt (tenant_id, status, receipt_date desc);

create table customer_receipt_allocation (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    receipt_id    uuid          not null,
    doc_type      varchar(20)   not null default 'SALES_INVOICE',
    -- A purchase invoice of another module: a plain column, checked through purchase.api in the service.
    invoice_id    uuid          not null,
    -- Copied from the invoice so the receipt always reads the same.
    doc_no        varchar(40)   not null,
    doc_date      date          not null,
    amount        numeric(18,4) not null,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint fk_customer_receipt_allocation_payment foreign key (receipt_id, tenant_id)
        references customer_receipt (id, tenant_id),
    constraint ck_customer_receipt_allocation_type check (doc_type in ('SALES_INVOICE')),
    constraint ck_customer_receipt_allocation_amount check (amount > 0 and amount < 100000000000000),
    -- One line per invoice: two lines for the same bill would hide a mistake.
    constraint uq_customer_receipt_allocation unique (receipt_id, invoice_id)
);
create index ix_customer_receipt_allocation_payment on customer_receipt_allocation (tenant_id, receipt_id);
create index ix_customer_receipt_allocation_invoice on customer_receipt_allocation (tenant_id, invoice_id);

-- Allocations are written with the payment and never change.
create function customer_receipt_allocation_guard() returns trigger language plpgsql as $$
begin
    raise exception 'a customer payment allocation is never edited or deleted: reverse the payment instead'
        using errcode = 'check_violation';
end $$;
create trigger trg_customer_receipt_allocation_guard before update or delete on customer_receipt_allocation
    for each row execute function customer_receipt_allocation_guard();

-- Allocated total never exceeds the payment amount (the rest is on account). Deferred to commit, so every line of one
-- payment is in before the sum is read.
create function customer_receipt_allocation_total() returns trigger language plpgsql as $$
declare
    paid numeric(18,4);
    allocated numeric(18,4);
begin
    select amount into paid from customer_receipt where id = new.receipt_id and tenant_id = new.tenant_id;
    select coalesce(sum(amount), 0) into allocated from customer_receipt_allocation
     where receipt_id = new.receipt_id and tenant_id = new.tenant_id;
    if allocated > paid then
        raise exception 'the allocations of a customer payment cannot exceed its amount' using errcode = 'check_violation';
    end if;
    return null;
end $$;
create constraint trigger trg_customer_receipt_allocation_total after insert on customer_receipt_allocation
    deferrable initially deferred for each row execute function customer_receipt_allocation_total();

-- A bill is never paid beyond its own total by receipts that still count (defence in depth: the service checks the
-- open amount, which is stricter because it also counts debit notes).
create function customer_receipt_allocation_invoice_cap() returns trigger language plpgsql as $$
declare
    bill numeric(18,4);
    allocated numeric(18,4);
begin
    select grand_total into bill from sales_invoice where id = new.invoice_id and tenant_id = new.tenant_id;
    if bill is null then
        raise exception 'the purchase invoice does not exist' using errcode = 'check_violation';
    end if;
    select coalesce(sum(a.amount), 0) into allocated
      from customer_receipt_allocation a
      join customer_receipt p on p.id = a.receipt_id and p.tenant_id = a.tenant_id
     where a.invoice_id = new.invoice_id and a.tenant_id = new.tenant_id and p.status <> 'REVERSED';
    if allocated > bill then
        raise exception 'receipts allocated to a purchase invoice cannot exceed its total' using errcode = 'check_violation';
    end if;
    return null;
end $$;
create constraint trigger trg_customer_receipt_allocation_invoice_cap after insert on customer_receipt_allocation
    deferrable initially deferred for each row execute function customer_receipt_allocation_invoice_cap();

-- A recorded payment never changes what it says. Only clearing a cheque and reversing may touch it, one way only.
create function customer_receipt_guard() returns trigger language plpgsql as $$
begin
    if tg_op = 'DELETE' then
        raise exception 'a customer payment is never deleted: reverse it' using errcode = 'check_violation';
    end if;
    if old.status = 'REVERSED' then
        raise exception 'a reversed customer payment is final' using errcode = 'check_violation';
    end if;
    if new.id <> old.id or new.tenant_id <> old.tenant_id or new.branch_id <> old.branch_id or new.fy_id <> old.fy_id
       or new.doc_no <> old.doc_no or new.customer_id <> old.customer_id or new.receipt_date <> old.receipt_date
       or new.amount <> old.amount or new.mode_code <> old.mode_code or new.mode_label <> old.mode_label
       or new.reference is distinct from old.reference or new.cheque_no is distinct from old.cheque_no
       or new.cheque_date is distinct from old.cheque_date or new.cheque_bank is distinct from old.cheque_bank
       or new.created_by <> old.created_by or new.created_at <> old.created_at
       or new.idempotency_key is distinct from old.idempotency_key or new.request_hash is distinct from old.request_hash then
        raise exception 'what a customer payment says cannot be edited: reverse it and record it again'
            using errcode = 'check_violation';
    end if;
    -- One way only: recorded -> cleared, recorded -> reversed, cleared -> reversed.
    if not ((old.status = 'RECORDED' and new.status in ('CLEARED', 'REVERSED'))
            or (old.status = 'CLEARED' and new.status = 'REVERSED')) then
        raise exception 'a customer payment can only be marked cleared or reversed, once' using errcode = 'check_violation';
    end if;
    if old.cleared_at is not null and new.cleared_at is distinct from old.cleared_at then
        raise exception 'the clearing date cannot be changed' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_customer_receipt_guard before update or delete on customer_receipt
    for each row execute function customer_receipt_guard();

alter table customer_receipt enable row level security;
create policy tenant_isolation on customer_receipt using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table customer_receipt_allocation enable row level security;
create policy tenant_isolation on customer_receipt_allocation using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Permissions (ADR-0014). Manage = record, mark a cheque cleared and reverse.
insert into permission (code, description) values
    ('payment.customer.view', 'See money received from customers'),
    ('payment.customer.manage', 'Record receipts from customers, mark cheques cleared and reverse a receipt');
insert into role_permission (role, permission_code) values
    ('OWNER', 'payment.customer.view'),
    ('ACCOUNTANT', 'payment.customer.view'),
    ('OWNER', 'payment.customer.manage'),
    ('ACCOUNTANT', 'payment.customer.manage');
