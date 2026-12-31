-- returns: purchase returns to a supplier (RET-03, /purchase/returns?supplier=[id], "Supplier returns" = the history).
-- This file creates the tables and the permission the HISTORY needs. Posting a return (stock OUT, debit note,
-- supplier ledger) is the "Purchase return" page (/purchase/returns/new) and is NOT built here: until it is, no row
-- can exist outside tests and the history shows its empty state.
-- Lifecycle (closed, like purchase_invoice.status): DRAFT -> POSTED -> (nothing), or DRAFT -> CANCELLED. A posted
-- return is never edited or deleted (AGENTS.md rule 6); a mistake is fixed with another document.
-- Rules in this file are mine (Prakalya to confirm): the reason list is the one in DOCUMENT_FIELDS.md section 5;
-- a return belongs to one branch and one supplier and may name the purchase invoice it goes against; each line names
-- the batch it takes stock out of (so the return is batch-wise, CALCULATIONS.md section 12); the amounts are a
-- snapshot of the original line's rate and GST, never recomputed from the master.

create table purchase_return (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    branch_id      uuid          not null,
    fy_id          uuid          not null,
    doc_no         varchar(40)   not null,
    doc_date       date          not null,
    party_id       uuid          not null,
    invoice_id     uuid,
    reason_list    varchar(50)   not null default 'purchase_return_reason',
    reason         varchar(30)   not null,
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
    constraint fk_purchase_return_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_purchase_return_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_purchase_return_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint fk_purchase_return_invoice foreign key (invoice_id, tenant_id)
        references purchase_invoice (id, tenant_id),
    -- the reason comes from the platform list (same pattern as salt.unit_list / unit_code)
    constraint ck_purchase_return_reason_list check (reason_list = 'purchase_return_reason'),
    constraint fk_purchase_return_reason foreign key (reason_list, reason) references lookup_option (list_code, code),
    constraint ck_purchase_return_status check (status in ('DRAFT', 'POSTED', 'CANCELLED')),
    constraint ck_purchase_return_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_purchase_return_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_purchase_return_amounts check (taxable_total >= 0 and cgst_total >= 0 and sgst_total >= 0
        and igst_total >= 0 and cess_total >= 0 and grand_total >= 0),
    -- posted_at: set exactly when the return is POSTED; cancelled_at / cancel_reason exactly when CANCELLED.
    constraint ck_purchase_return_posted check ((status = 'POSTED') = (posted_at is not null)),
    constraint ck_purchase_return_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_purchase_return_cancel_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_purchase_return_tenant_id unique (id, tenant_id),
    constraint uq_purchase_return_branch unique (id, tenant_id, branch_id),
    constraint uq_purchase_return_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create index ix_purchase_return_list on purchase_return (tenant_id, doc_date desc, id desc);
create index ix_purchase_return_supplier on purchase_return (tenant_id, party_id, doc_date desc);
create index ix_purchase_return_branch on purchase_return (tenant_id, branch_id);
create index ix_purchase_return_status on purchase_return (tenant_id, status);
create index ix_purchase_return_invoice on purchase_return (tenant_id, invoice_id) where invoice_id is not null;

create table purchase_return_line (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    branch_id   uuid          not null,
    return_id   uuid          not null,
    line_no     integer       not null,
    item_id     uuid          not null references item (id),
    batch_id    uuid          not null,
    qty         numeric(14,3) not null,
    rate        numeric(18,4) not null,
    taxable     numeric(18,4) not null,
    gst_rate    numeric(7,4)  not null,
    cgst        numeric(18,4) not null default 0,
    sgst        numeric(18,4) not null default 0,
    igst        numeric(18,4) not null default 0,
    line_total  numeric(18,4) not null,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    -- the line is in the same branch as its return and takes stock out of a batch of that branch
    constraint fk_purchase_return_line_return foreign key (return_id, tenant_id, branch_id)
        references purchase_return (id, tenant_id, branch_id),
    constraint fk_purchase_return_line_batch foreign key (batch_id, tenant_id, branch_id)
        references batch (id, tenant_id, branch_id),
    constraint ck_purchase_return_line_no check (line_no >= 1),
    constraint ck_purchase_return_line_qty check (qty > 0 and qty < 100000),
    constraint ck_purchase_return_line_money check (rate >= 0 and rate < 1000000 and taxable >= 0 and cgst >= 0
        and sgst >= 0 and igst >= 0 and line_total >= 0),
    constraint ck_purchase_return_line_gst_rate check (gst_rate >= 0),
    constraint uq_purchase_return_line_no unique (return_id, line_no),
    constraint uq_purchase_return_line_batch unique (return_id, batch_id)
);
create index ix_purchase_return_line_return on purchase_return_line (tenant_id, return_id);
create index ix_purchase_return_line_item on purchase_return_line (tenant_id, item_id);

alter table purchase_return enable row level security;
create policy tenant_isolation on purchase_return using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table purchase_return_line enable row level security;
create policy tenant_isolation on purchase_return_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- reasons (DOCUMENT_FIELDS.md section 5: expiry, breakage, short-dated, wrong item, rate difference) ----------
insert into lookup_option (list_code, code, label, sort_order) values
    ('purchase_return_reason', 'EXPIRED', 'Expired', 1),
    ('purchase_return_reason', 'BREAKAGE', 'Breakage', 2),
    ('purchase_return_reason', 'SHORT_DATED', 'Short-dated', 3),
    ('purchase_return_reason', 'WRONG_ITEM', 'Wrong item', 4),
    ('purchase_return_reason', 'RATE_DIFFERENCE', 'Rate difference', 5);

-- ---------- permission (seed) ----------
insert into permission_module (code, label, sort_order)
    select 'returns', 'Returns', coalesce(max(sort_order), 0) + 1 from permission_module;
-- PAGES.md: Supplier returns is for OW BM IM. Seeing the history and (later) posting a return are separate permissions.
insert into permission (code, description) values
    ('returns.purchase.view', 'See purchase returns to suppliers');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.purchase.view'),
    ('BRANCH_MANAGER', 'returns.purchase.view'),
    ('INVENTORY_MANAGER', 'returns.purchase.view');
