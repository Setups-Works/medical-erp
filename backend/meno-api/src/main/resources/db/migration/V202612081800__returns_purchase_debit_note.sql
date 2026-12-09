-- returns: debit notes raised on suppliers (RET-03, /purchase/debit-notes). This file creates what the LIST and the
-- detail need. Raising a debit note (when a purchase return is posted, with its GST reversal and the supplier ledger)
-- is NOT built: the return and debit note GST rules (R-08) are not signed off and there is no ledger. Until then no
-- row can exist outside tests and the list shows its empty state.
-- Rules in this file are the builder's (Prakalya to confirm): same closed lifecycle as purchase_return (DRAFT, POSTED,
-- CANCELLED); one branch and one supplier; it may name the purchase return it was raised for, which is then of the
-- same branch and supplier; the amounts are a snapshot, never recomputed.

-- lets a debit note prove its return belongs to the same branch and supplier
alter table purchase_return add constraint uq_purchase_return_party unique (id, tenant_id, branch_id, party_id);

create table purchase_debit_note (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    branch_id      uuid          not null,
    fy_id          uuid          not null,
    doc_no         varchar(40)   not null,
    doc_date       date          not null,
    party_id       uuid          not null,
    return_id      uuid,
    notes          varchar(500),
    status         varchar(10)   not null default 'DRAFT',
    taxable_total  numeric(18,4) not null default 0,
    cgst_total     numeric(18,4) not null default 0,
    sgst_total     numeric(18,4) not null default 0,
    igst_total     numeric(18,4) not null default 0,
    cess_total     numeric(18,4) not null default 0,
    round_off      numeric(18,4) not null default 0,
    grand_total    numeric(18,4) not null default 0,
    posted_at      timestamptz,
    cancelled_at   timestamptz,
    cancel_reason  varchar(200),
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint fk_purchase_debit_note_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_purchase_debit_note_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_purchase_debit_note_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint fk_purchase_debit_note_return foreign key (return_id, tenant_id, branch_id, party_id)
        references purchase_return (id, tenant_id, branch_id, party_id),
    constraint ck_purchase_debit_note_status check (status in ('DRAFT', 'POSTED', 'CANCELLED')),
    constraint ck_purchase_debit_note_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_purchase_debit_note_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_purchase_debit_note_amounts check (taxable_total >= 0 and cgst_total >= 0 and sgst_total >= 0
        and igst_total >= 0 and cess_total >= 0 and grand_total >= 0),
    constraint ck_purchase_debit_note_posted check ((status = 'POSTED') = (posted_at is not null)),
    constraint ck_purchase_debit_note_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_purchase_debit_note_cancel_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_purchase_debit_note_tenant_id unique (id, tenant_id),
    constraint uq_purchase_debit_note_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create index ix_purchase_debit_note_list on purchase_debit_note (tenant_id, doc_date desc, id desc);
create index ix_purchase_debit_note_supplier on purchase_debit_note (tenant_id, party_id, doc_date desc);
create index ix_purchase_debit_note_status on purchase_debit_note (tenant_id, status);
create index ix_purchase_debit_note_return on purchase_debit_note (tenant_id, return_id) where return_id is not null;

alter table purchase_debit_note enable row level security;
create policy tenant_isolation on purchase_debit_note using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- PAGES.md: Purchase debit note is for OW AC.
insert into permission (code, description) values
    ('returns.debitnote.view', 'See debit notes raised on suppliers');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.debitnote.view'),
    ('ACCOUNTANT', 'returns.debitnote.view');
