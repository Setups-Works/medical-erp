-- Collection tagging (WHS-21, /wholesale/collections): outstanding sales invoices are tagged to a salesman or collector on
-- a numbered collection sheet, the sheet is printed, what the collector brings back is noted against each bill, and a
-- report compares what was assigned with what was collected. A collection entry is the collector's report, not a
-- receipt: it never touches the ledger or the invoice's balance (the receipt is still recorded on the Receipts page and
-- is what settles the bill). A bill is on at most one OPEN sheet at a time (partial unique index on active lines).

insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'COL', 'Collection sheet', 35);

create table collection_sheet (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null,
    fy_id           uuid          not null,
    doc_no          varchar(40)   not null,
    sheet_date      date          not null,
    salesman_id     uuid          not null references salesman (id),
    notes           varchar(300),
    status          varchar(10)   not null default 'OPEN',
    closed_at       timestamptz,
    closed_by       uuid,
    cancelled_at    timestamptz,
    cancel_reason   varchar(200),
    idempotency_key uuid,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_collection_sheet_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_collection_sheet_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint ck_collection_sheet_status check (status in ('OPEN', 'CLOSED', 'CANCELLED')),
    constraint ck_collection_sheet_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_collection_sheet_notes check (notes is null or length(btrim(notes)) between 1 and 300),
    constraint ck_collection_sheet_closed check ((status = 'CLOSED') = (closed_at is not null)
        and (status = 'CLOSED') = (closed_by is not null)),
    constraint ck_collection_sheet_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)
        and (status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_collection_sheet_tenant_id unique (id, tenant_id),
    constraint uq_collection_sheet_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_collection_sheet_idempotency on collection_sheet (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_collection_sheet_list on collection_sheet (tenant_id, sheet_date desc, id desc);
create index ix_collection_sheet_salesman on collection_sheet (tenant_id, salesman_id, status);

create table collection_sheet_line (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    sheet_id        uuid          not null,
    line_no         integer       not null,
    customer_id     uuid          not null,
    invoice_id      uuid          not null,
    invoice_no      varchar(40)   not null,
    invoice_date    date          not null,
    due_date        date,
    assigned_amount numeric(18,4) not null,
    -- true while the sheet is OPEN: the bill can then be on no other open sheet.
    active          boolean       not null default true,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_collection_line_sheet foreign key (sheet_id, tenant_id) references collection_sheet (id, tenant_id),
    constraint fk_collection_line_customer foreign key (customer_id, tenant_id) references party (id, tenant_id),
    constraint fk_collection_line_invoice foreign key (invoice_id, tenant_id) references sales_invoice (id, tenant_id),
    constraint ck_collection_line_no check (line_no >= 1),
    constraint ck_collection_line_amount check (assigned_amount > 0 and assigned_amount < 1000000000),
    constraint uq_collection_line_tenant_id unique (id, tenant_id),
    constraint uq_collection_line_sheet_no unique (sheet_id, line_no),
    constraint uq_collection_line_sheet_invoice unique (sheet_id, invoice_id)
);
create unique index ux_collection_line_active_invoice on collection_sheet_line (tenant_id, invoice_id) where active;
create index ix_collection_line_sheet on collection_sheet_line (tenant_id, sheet_id);

create table collection_entry (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    sheet_id        uuid          not null,
    line_id         uuid          not null,
    amount          numeric(18,4) not null,
    collected_on    date          not null,
    reference       varchar(40),
    note            varchar(200),
    recorded_by     uuid          not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_collection_entry_line foreign key (line_id, tenant_id) references collection_sheet_line (id, tenant_id),
    constraint fk_collection_entry_sheet foreign key (sheet_id, tenant_id) references collection_sheet (id, tenant_id),
    constraint ck_collection_entry_amount check (amount > 0 and amount < 1000000000),
    constraint ck_collection_entry_reference check (reference is null or length(btrim(reference)) between 1 and 40),
    constraint ck_collection_entry_note check (note is null or length(btrim(note)) between 1 and 200)
);
create index ix_collection_entry_line on collection_entry (tenant_id, line_id);
create index ix_collection_entry_sheet on collection_entry (tenant_id, sheet_id);

alter table collection_sheet enable row level security;
create policy tenant_isolation on collection_sheet using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table collection_sheet_line enable row level security;
create policy tenant_isolation on collection_sheet_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table collection_entry enable row level security;
create policy tenant_isolation on collection_entry using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('payment.collection.view', 'See collection sheets and the assigned-vs-collected report'),
    ('payment.collection.manage', 'Tag bills to a collector, note collections and close or cancel collection sheets');
insert into role_permission (role, permission_code) values
    ('OWNER', 'payment.collection.view'),
    ('OWNER', 'payment.collection.manage'),
    ('BRANCH_MANAGER', 'payment.collection.view'),
    ('BRANCH_MANAGER', 'payment.collection.manage'),
    ('ACCOUNTANT', 'payment.collection.view'),
    ('ACCOUNTANT', 'payment.collection.manage');
