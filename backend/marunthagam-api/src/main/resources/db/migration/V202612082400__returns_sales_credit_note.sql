-- returns: credit notes given to customers (RET-02, /sales/credit-notes "Customer adjustments"). This file creates what
-- the LIST and the detail need. Raising a credit note (when a sales return is posted, with its GST reversal and the
-- customer ledger), the settlement (refund, adjust against outstanding, carry forward), printing and GST are NOT built:
-- the return and credit note GST rules (R-08) are not signed off and there is no ledger. Until then no row can exist
-- outside tests and the list shows its empty state. Mirrors purchase_debit_note (V202612081800).
-- Rules in this file are the builder's (Prakalya to confirm):
--  * same closed lifecycle as sales_return: DRAFT, POSTED, CANCELLED; a posted note is never edited (a mistake is fixed
--    with another document);
--  * one branch; the customer is optional (a walk-in is party_id null, the typed name kept in customer_name, with the
--    GSTIN as it was, both snapshots like sales_invoice); it may name the sales return it was raised for and the sales
--    invoice it adjusts, each of the same branch;
--  * the settlement is one of the three RET-02 lists "refund, adjust against outstanding, or future bills", read from
--    the platform list credit_note_settle_mode; it may stay undecided while a note is a DRAFT or CANCELLED, but a
--    POSTED note has one;
--  * the amounts are a snapshot, never recomputed.

create table sales_credit_note (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    credit_note_no   varchar(40)   not null,
    note_date        date          not null,
    party_id         uuid,
    customer_name    varchar(200),
    customer_gstin   varchar(15),
    sales_return_id  uuid,
    sales_invoice_id uuid,
    settle_list      varchar(50)   not null default 'credit_note_settle_mode',
    settle_mode      varchar(30),
    notes            varchar(500),
    status           varchar(10)   not null default 'DRAFT',
    taxable_total    numeric(18,4) not null default 0,
    cgst_total       numeric(18,4) not null default 0,
    sgst_total       numeric(18,4) not null default 0,
    igst_total       numeric(18,4) not null default 0,
    cess_total       numeric(18,4) not null default 0,
    round_off        numeric(18,4) not null default 0,
    grand_total      numeric(18,4) not null default 0,
    idempotency_key  uuid,
    posted_at        timestamptz,
    cancelled_at     timestamptz,
    cancel_reason    varchar(200),
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_sales_credit_note_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_sales_credit_note_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_sales_credit_note_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    -- the return and the invoice are optional (null is not checked); when named they are the tenant's own, same branch
    constraint fk_sales_credit_note_return foreign key (sales_return_id, tenant_id, branch_id)
        references sales_return (id, tenant_id, branch_id),
    constraint fk_sales_credit_note_invoice foreign key (sales_invoice_id, tenant_id, branch_id)
        references sales_invoice (id, tenant_id, branch_id),
    constraint ck_sales_credit_note_settle_list check (settle_list = 'credit_note_settle_mode'),
    -- a null settle_mode is not checked (undecided)
    constraint fk_sales_credit_note_settle foreign key (settle_list, settle_mode)
        references lookup_option (list_code, code),
    constraint ck_sales_credit_note_status check (status in ('DRAFT', 'POSTED', 'CANCELLED')),
    constraint ck_sales_credit_note_no check (length(btrim(credit_note_no)) between 1 and 40),
    constraint ck_sales_credit_note_customer_name check (customer_name is null
        or (length(btrim(customer_name)) between 1 and 200 and customer_name !~ '[[:cntrl:]]')),
    constraint ck_sales_credit_note_customer_gstin check (customer_gstin is null
        or customer_gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'),
    constraint ck_sales_credit_note_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_sales_credit_note_amounts check (taxable_total >= 0 and cgst_total >= 0 and sgst_total >= 0
        and igst_total >= 0 and cess_total >= 0 and grand_total >= 0),
    -- a posted note says how the customer is settled
    constraint ck_sales_credit_note_settle_posted check (status <> 'POSTED' or settle_mode is not null),
    -- posted_at: set exactly when POSTED; cancelled_at / cancel_reason exactly when CANCELLED.
    constraint ck_sales_credit_note_posted check ((status = 'POSTED') = (posted_at is not null)),
    constraint ck_sales_credit_note_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_sales_credit_note_cancel_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_sales_credit_note_tenant_id unique (id, tenant_id),
    constraint uq_sales_credit_note_no unique (tenant_id, branch_id, fy_id, credit_note_no)
);
create unique index ux_sales_credit_note_idempotency on sales_credit_note (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_sales_credit_note_list on sales_credit_note (tenant_id, note_date desc, id desc);
create index ix_sales_credit_note_branch on sales_credit_note (tenant_id, branch_id, note_date desc);
create index ix_sales_credit_note_party on sales_credit_note (tenant_id, party_id, note_date desc)
    where party_id is not null;
create index ix_sales_credit_note_status on sales_credit_note (tenant_id, status);
create index ix_sales_credit_note_return on sales_credit_note (tenant_id, sales_return_id)
    where sales_return_id is not null;
create index ix_sales_credit_note_invoice on sales_credit_note (tenant_id, sales_invoice_id)
    where sales_invoice_id is not null;

alter table sales_credit_note enable row level security;
create policy tenant_isolation on sales_credit_note using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- settlement choices (RET-02 names these three; the labels are the builder's, Prakalya to confirm) ----------
insert into lookup_option (list_code, code, label, sort_order) values
    ('credit_note_settle_mode', 'REFUND', 'Refund', 1),
    ('credit_note_settle_mode', 'ADJUST_OUTSTANDING', 'Adjust against outstanding', 2),
    ('credit_note_settle_mode', 'CARRY_FORWARD', 'Use on future bills', 3);

-- ---------- permission (seed) ----------
-- PAGES.md: Credit notes is for OW BM AC.
insert into permission (code, description) values
    ('returns.creditnote.view', 'See credit notes given to customers');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.creditnote.view'),
    ('BRANCH_MANAGER', 'returns.creditnote.view'),
    ('ACCOUNTANT', 'returns.creditnote.view');
