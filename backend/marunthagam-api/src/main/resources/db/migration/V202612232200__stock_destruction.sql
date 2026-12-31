-- compliance: stock destruction register (CMP-14, /compliance/destruction). The record of expired or damaged stock that was destroyed: which batches and how many, when, by
-- what method and where, who witnessed it, linked to the approved write-off (stock adjustment) that took the stock out of the books. Recording moves no stock (the adjustment
-- did); a record is never edited, a mistaken one is cancelled with a reason and gives its quantities back. ⚠ The rules are the builder's (RESEARCHED_ANSWERS.md, confidence C).
insert into stock_adjustment_reason (code, label, direction, sort_order) values ('EXPIRED', 'Expired stock', 'DECREASE', 5) on conflict do nothing;

insert into lookup_option (list_code, code, label, sort_order) values
    ('destruction_reason', 'EXPIRED', 'Expired', 1),
    ('destruction_reason', 'DAMAGED', 'Damaged', 2),
    ('destruction_reason', 'RECALLED', 'Recalled or quarantined', 3),
    ('destruction_reason', 'OTHER', 'Other', 4),
    ('destruction_method', 'INCINERATION', 'Incineration', 1),
    ('destruction_method', 'ENCAPSULATION', 'Encapsulation', 2),
    ('destruction_method', 'LANDFILL', 'Controlled landfill', 3),
    ('destruction_method', 'CHEMICAL', 'Chemical treatment', 4),
    ('destruction_method', 'AGENCY', 'Handed to an authorised agency', 5),
    ('document_type', 'DST', 'Stock destruction record', 46);

create table stock_destruction (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    branch_id      uuid          not null,
    fy_id          uuid          not null,
    doc_no         varchar(40)   not null,
    destroyed_on   date          not null,
    adjustment_id  uuid          not null,
    adjustment_no  varchar(40)   not null,
    reason_code    varchar(20)   not null,
    method_code    varchar(20)   not null,
    location       varchar(200)  not null,
    agency         varchar(120),
    notes          varchar(300),
    status         varchar(10)   not null default 'POSTED',
    cancelled_at   timestamptz,
    cancel_reason  varchar(200),
    idempotency_key varchar(64),
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint fk_stock_destruction_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_stock_destruction_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_stock_destruction_adjustment foreign key (adjustment_id) references stock_adjustment (id),
    constraint ck_stock_destruction_status check (status in ('POSTED', 'CANCELLED')),
    constraint ck_stock_destruction_cancel check ((status = 'CANCELLED') = (cancelled_at is not null and cancel_reason is not null)),
    constraint ck_stock_destruction_text check (location = btrim(location) and char_length(location) between 1 and 200 and (agency is null or char_length(btrim(agency)) between 1 and 120) and (notes is null or char_length(btrim(notes)) between 1 and 300)),
    constraint uq_stock_destruction_tenant_id unique (id, tenant_id),
    constraint uq_stock_destruction_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_stock_destruction_key on stock_destruction (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_stock_destruction_list on stock_destruction (tenant_id, destroyed_on desc, id desc);
create index ix_stock_destruction_adjustment on stock_destruction (tenant_id, adjustment_id);

create table stock_destruction_line (
    id                  uuid          primary key,
    tenant_id           uuid          not null references tenant (id),
    destruction_id      uuid          not null,
    line_no             integer       not null,
    adjustment_line_id  uuid          not null,
    batch_id            uuid          not null,
    item_id             uuid          not null,
    item_name           varchar(200)  not null,
    batch_no            varchar(40)   not null,
    expiry_date         date,
    qty                 numeric(18,4) not null,
    constraint fk_stock_destruction_line_doc foreign key (destruction_id, tenant_id) references stock_destruction (id, tenant_id),
    constraint ck_stock_destruction_line_qty check (qty > 0 and qty < 10000000),
    constraint uq_stock_destruction_line unique (destruction_id, adjustment_line_id)
);
create index ix_stock_destruction_line_adj on stock_destruction_line (tenant_id, adjustment_line_id);

create table stock_destruction_witness (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    destruction_id uuid          not null,
    line_no        integer       not null,
    name           varchar(100)  not null,
    designation    varchar(100),
    constraint fk_stock_destruction_witness_doc foreign key (destruction_id, tenant_id) references stock_destruction (id, tenant_id),
    constraint ck_stock_destruction_witness check (name = btrim(name) and char_length(name) between 1 and 100 and (designation is null or char_length(btrim(designation)) between 1 and 100))
);
create index ix_stock_destruction_witness on stock_destruction_witness (tenant_id, destruction_id);

alter table stock_destruction enable row level security;
create policy tenant_isolation on stock_destruction using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table stock_destruction_line enable row level security;
create policy tenant_isolation on stock_destruction_line using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table stock_destruction_witness enable row level security;
create policy tenant_isolation on stock_destruction_witness using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('compliance.destruction.view', 'See the stock destruction register'),
    ('compliance.destruction.manage', 'Record and cancel the destruction of expired or damaged stock');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.destruction.view'), ('OWNER', 'compliance.destruction.manage'),
    ('PHARMACIST', 'compliance.destruction.view'), ('PHARMACIST', 'compliance.destruction.manage'),
    ('BRANCH_MANAGER', 'compliance.destruction.view'), ('BRANCH_MANAGER', 'compliance.destruction.manage'),
    ('INVENTORY_MANAGER', 'compliance.destruction.view');
