-- returns: supplier claims (RET-04, /purchase/claims): an expiry or breakage claim raised on a supplier for a list of
-- batches, tracked until the supplier's credit note arrives. A claim is a RECORD: it takes no stock out and posts no
-- voucher (the Purchase return page and the ledger are not built); settling it records the credit note the supplier sent.
-- Lifecycle (closed list, like purchase_return.status):
--   OPEN -> SUBMITTED -> SETTLED (credit note received) | REJECTED (supplier refused)
--   OPEN -> CANCELLED (raised by mistake)
-- A claim that left OPEN is never edited or deleted (AGENTS.md rule 6); a mistake is a new claim.
-- Rules in this file are mine (Prakalya to confirm): the two claim types (data, a lookup list), one branch and one
-- supplier per claim, lines name medicine + batch + expiry + quantity + the rate claimed (typed, not read from stock:
-- batches carry no supplier yet), a medicine + batch + expiry once per claim, and the credit the supplier gives may
-- differ from the amount claimed.

create table supplier_claim (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    doc_no           varchar(40)   not null,
    doc_date         date          not null,
    party_id         uuid          not null,
    type_list        varchar(50)   not null default 'supplier_claim_type',
    claim_type       varchar(30)   not null,
    notes            varchar(500),
    status           varchar(10)   not null default 'OPEN',
    claimed_total    numeric(18,4) not null default 0,
    submitted_at     timestamptz,
    credit_note_no   varchar(40),
    credit_note_date date,
    credit_amount    numeric(18,4),
    settled_at       timestamptz,
    closed_at        timestamptz,
    close_reason     varchar(200),
    idempotency_key  uuid,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_supplier_claim_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_supplier_claim_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_supplier_claim_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    -- the claim type comes from the platform list (same pattern as purchase_return.reason)
    constraint ck_supplier_claim_type_list check (type_list = 'supplier_claim_type'),
    constraint fk_supplier_claim_type foreign key (type_list, claim_type) references lookup_option (list_code, code),
    constraint ck_supplier_claim_status check (status in ('OPEN', 'SUBMITTED', 'SETTLED', 'REJECTED', 'CANCELLED')),
    constraint ck_supplier_claim_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_supplier_claim_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_supplier_claim_total check (claimed_total >= 0 and claimed_total < 10000000000),
    -- submitted_at is set exactly once the claim went to the supplier (so also when it was then settled or rejected)
    constraint ck_supplier_claim_submitted check ((status in ('SUBMITTED', 'SETTLED', 'REJECTED')) = (submitted_at is not null)),
    -- the credit note is set exactly when the claim is SETTLED
    constraint ck_supplier_claim_settled check ((status = 'SETTLED') = (settled_at is not null)
        and (status = 'SETTLED') = (credit_note_no is not null)
        and (status = 'SETTLED') = (credit_note_date is not null)
        and (status = 'SETTLED') = (credit_amount is not null)),
    constraint ck_supplier_claim_credit check (credit_note_no is null or length(btrim(credit_note_no)) between 1 and 40),
    constraint ck_supplier_claim_credit_amount check (credit_amount is null or (credit_amount > 0 and credit_amount < 10000000000)),
    -- the reason is set exactly when the claim ended without a credit note (REJECTED or CANCELLED)
    constraint ck_supplier_claim_closed check ((status in ('REJECTED', 'CANCELLED')) = (closed_at is not null)
        and (status in ('REJECTED', 'CANCELLED')) = (close_reason is not null)
        and (close_reason is null or length(btrim(close_reason)) between 1 and 200)),
    constraint uq_supplier_claim_tenant_id unique (id, tenant_id),
    constraint uq_supplier_claim_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
-- A retried create (same Idempotency-Key) returns the first claim instead of a second one.
create unique index ux_supplier_claim_idempotency on supplier_claim (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_supplier_claim_list on supplier_claim (tenant_id, doc_date desc, id desc);
create index ix_supplier_claim_supplier on supplier_claim (tenant_id, party_id, doc_date desc);
create index ix_supplier_claim_branch on supplier_claim (tenant_id, branch_id);
create index ix_supplier_claim_status on supplier_claim (tenant_id, status);

create table supplier_claim_line (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    claim_id    uuid          not null,
    line_no     integer       not null,
    item_id     uuid          not null references item (id),
    batch_no    varchar(30)   not null,
    expiry_date date          not null,
    qty         numeric(14,3) not null,
    rate        numeric(18,4) not null,
    amount      numeric(18,4) not null,
    notes       varchar(200),
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_supplier_claim_line_claim foreign key (claim_id, tenant_id) references supplier_claim (id, tenant_id),
    constraint ck_supplier_claim_line_no check (line_no >= 1),
    constraint ck_supplier_claim_line_batch check (length(btrim(batch_no)) between 1 and 30),
    constraint ck_supplier_claim_line_qty check (qty > 0 and qty < 100000),
    constraint ck_supplier_claim_line_rate check (rate > 0 and rate < 1000000),
    constraint ck_supplier_claim_line_amount check (amount > 0 and amount < 10000000000),
    constraint ck_supplier_claim_line_notes check (notes is null or length(btrim(notes)) between 1 and 200),
    constraint uq_supplier_claim_line_no unique (claim_id, line_no)
);
-- A medicine + batch + expiry once per claim (batch compared without case or surrounding spaces).
create unique index ux_supplier_claim_line_batch
    on supplier_claim_line (claim_id, item_id, lower(btrim(batch_no)), expiry_date);
create index ix_supplier_claim_line_item on supplier_claim_line (tenant_id, item_id);
create index ix_supplier_claim_line_claim on supplier_claim_line (tenant_id, claim_id);

alter table supplier_claim enable row level security;
create policy tenant_isolation on supplier_claim using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table supplier_claim_line enable row level security;
create policy tenant_isolation on supplier_claim_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- claim types (RET-04: expiry return, breakage claim) and the number series document type ----------
insert into lookup_option (list_code, code, label, sort_order) values
    ('supplier_claim_type', 'EXPIRY', 'Expiry', 1),
    ('supplier_claim_type', 'BREAKAGE', 'Breakage', 2);
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'SUPPLIER_CLAIM', 'Supplier claim', 11);

-- ---------- permissions (seed; the 'returns' permission module exists since V202612080900) ----------
-- PAGES.md: Supplier claims is for OW BM IM AC. Seeing claims and changing them are separate permissions.
insert into permission (code, description) values
    ('returns.claim.view', 'See claims raised on suppliers'),
    ('returns.claim.manage', 'Raise supplier claims and record what the supplier answers');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.claim.view'), ('OWNER', 'returns.claim.manage'),
    ('BRANCH_MANAGER', 'returns.claim.view'), ('BRANCH_MANAGER', 'returns.claim.manage'),
    ('INVENTORY_MANAGER', 'returns.claim.view'), ('INVENTORY_MANAGER', 'returns.claim.manage'),
    ('ACCOUNTANT', 'returns.claim.view'), ('ACCOUNTANT', 'returns.claim.manage');
