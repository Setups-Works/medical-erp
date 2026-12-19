-- returns: retailer / customer claims (WHS-13, /purchase/claims "Return claims tracking" and /wholesale/claims): a claim a
-- customer or retailer makes on us for short supply, damaged goods or a rate difference, tracked until it is resolved by a
-- credit note. A claim is a RECORD: it moves no stock and posts no voucher or credit note (the sales credit note flow is
-- not built, R-08); resolving it stores the credit note number, date and amount we gave.
-- Lifecycle (closed list): OPEN -> RESOLVED (credit note given) | REJECTED (we refused) ; OPEN -> CANCELLED (mistake).
-- A claim that left OPEN is never edited or deleted (AGENTS.md rule 6); a mistake is a new claim.
-- Rules in this file are mine (Prakalya to confirm): the three claim types (data, a lookup list), one branch and one
-- customer per claim, lines name medicine + quantity + the amount per unit to credit (a batch number is optional because
-- a short supply or a rate difference may not be about one batch), a medicine + batch once per claim, an optional
-- reference to the customer's bill, and the credit given may differ from the amount claimed.

create table customer_claim (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    doc_no           varchar(40)   not null,
    doc_date         date          not null,
    party_id         uuid          not null,
    type_list        varchar(50)   not null default 'customer_claim_type',
    claim_type       varchar(30)   not null,
    invoice_ref      varchar(40),
    notes            varchar(500),
    status           varchar(10)   not null default 'OPEN',
    claimed_total    numeric(18,4) not null default 0,
    credit_note_no   varchar(40),
    credit_note_date date,
    credit_amount    numeric(18,4),
    resolved_at      timestamptz,
    closed_at        timestamptz,
    close_reason     varchar(200),
    idempotency_key  uuid,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_customer_claim_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_customer_claim_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_customer_claim_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_customer_claim_type_list check (type_list = 'customer_claim_type'),
    constraint fk_customer_claim_type foreign key (type_list, claim_type) references lookup_option (list_code, code),
    constraint ck_customer_claim_status check (status in ('OPEN', 'RESOLVED', 'REJECTED', 'CANCELLED')),
    constraint ck_customer_claim_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_customer_claim_invoice_ref check (invoice_ref is null or length(btrim(invoice_ref)) between 1 and 40),
    constraint ck_customer_claim_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_customer_claim_total check (claimed_total >= 0 and claimed_total < 10000000000),
    -- the credit note is set exactly when the claim is RESOLVED
    constraint ck_customer_claim_resolved check ((status = 'RESOLVED') = (resolved_at is not null)
        and (status = 'RESOLVED') = (credit_note_no is not null)
        and (status = 'RESOLVED') = (credit_note_date is not null)
        and (status = 'RESOLVED') = (credit_amount is not null)),
    constraint ck_customer_claim_credit check (credit_note_no is null or length(btrim(credit_note_no)) between 1 and 40),
    constraint ck_customer_claim_credit_amount check (credit_amount is null or (credit_amount > 0 and credit_amount < 10000000000)),
    -- the reason is set exactly when the claim ended without a credit note (REJECTED or CANCELLED)
    constraint ck_customer_claim_closed check ((status in ('REJECTED', 'CANCELLED')) = (closed_at is not null)
        and (status in ('REJECTED', 'CANCELLED')) = (close_reason is not null)
        and (close_reason is null or length(btrim(close_reason)) between 1 and 200)),
    constraint uq_customer_claim_tenant_id unique (id, tenant_id),
    constraint uq_customer_claim_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_customer_claim_idempotency on customer_claim (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_customer_claim_list on customer_claim (tenant_id, doc_date desc, id desc);
create index ix_customer_claim_customer on customer_claim (tenant_id, party_id, doc_date desc);
create index ix_customer_claim_branch on customer_claim (tenant_id, branch_id);
create index ix_customer_claim_status on customer_claim (tenant_id, status);

create table customer_claim_line (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    claim_id    uuid          not null,
    line_no     integer       not null,
    item_id     uuid          not null references item (id),
    batch_no    varchar(30),
    qty         numeric(14,3) not null,
    rate        numeric(18,4) not null,
    amount      numeric(18,4) not null,
    notes       varchar(200),
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_customer_claim_line_claim foreign key (claim_id, tenant_id) references customer_claim (id, tenant_id),
    constraint ck_customer_claim_line_no check (line_no >= 1),
    constraint ck_customer_claim_line_batch check (batch_no is null or length(btrim(batch_no)) between 1 and 30),
    constraint ck_customer_claim_line_qty check (qty > 0 and qty < 100000),
    constraint ck_customer_claim_line_rate check (rate > 0 and rate < 1000000),
    constraint ck_customer_claim_line_amount check (amount > 0 and amount < 10000000000),
    constraint ck_customer_claim_line_notes check (notes is null or length(btrim(notes)) between 1 and 200),
    constraint uq_customer_claim_line_no unique (claim_id, line_no)
);
-- A medicine + batch once per claim (no batch counts as one "no batch" line; case and edge spaces ignored).
create unique index ux_customer_claim_line_batch
    on customer_claim_line (claim_id, item_id, lower(btrim(coalesce(batch_no, ''))));
create index ix_customer_claim_line_item on customer_claim_line (tenant_id, item_id);
create index ix_customer_claim_line_claim on customer_claim_line (tenant_id, claim_id);

alter table customer_claim enable row level security;
create policy tenant_isolation on customer_claim using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table customer_claim_line enable row level security;
create policy tenant_isolation on customer_claim_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- claim types (WHS-13: short supply, damage, rate difference) and the number series document type ----------
insert into lookup_option (list_code, code, label, sort_order) values
    ('customer_claim_type', 'SHORT_SUPPLY', 'Short supply', 1),
    ('customer_claim_type', 'DAMAGE', 'Damaged goods', 2),
    ('customer_claim_type', 'RATE_DIFFERENCE', 'Rate difference', 3);
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'CUSTOMER_CLAIM', 'Customer claim', 15);

-- ---------- permissions: Return claims tracking is for OW BM AC (PAGES.md); seeing and changing are separate ----------
insert into permission (code, description) values
    ('returns.customerclaim.view', 'See claims made by customers and retailers'),
    ('returns.customerclaim.manage', 'Record customer claims and how they were resolved');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.customerclaim.view'), ('OWNER', 'returns.customerclaim.manage'),
    ('BRANCH_MANAGER', 'returns.customerclaim.view'), ('BRANCH_MANAGER', 'returns.customerclaim.manage'),
    ('ACCOUNTANT', 'returns.customerclaim.view'), ('ACCOUNTANT', 'returns.customerclaim.manage');
