-- inventory: physical stock count / cycle count with variance posting (INV-09, /inventory/audit).
-- A count takes a snapshot of what the system says each batch of a branch holds (the whole branch, or only chosen medicines for
-- a cycle count), people enter what is on the shelf, and posting writes each difference as one COUNT ledger row (AGENTS.md rule 4).
-- A posted count is never edited. Rules marked "mine" are the builder's (RESEARCHED_ANSWERS.md).

insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'SC', 'Stock count', 33);

create table stock_count (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    branch_id     uuid         not null references branch (id),
    fy_id         uuid         not null references financial_year (id),
    doc_no        varchar(40)  not null,
    doc_date      date         not null,
    scope         varchar(5)   not null,
    status        varchar(10)  not null default 'COUNTING',
    notes         varchar(300),
    idempotency_key uuid,
    posted_at     timestamptz,
    posted_by     uuid,
    cancelled_at  timestamptz,
    cancelled_by  uuid,
    cancel_reason varchar(200),
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint uq_stock_count_id_tenant unique (id, tenant_id),
    constraint uq_stock_count_no unique (tenant_id, branch_id, fy_id, doc_no),
    constraint ck_stock_count_scope check (scope in ('ALL', 'ITEMS')),
    constraint ck_stock_count_status check (status in ('COUNTING', 'POSTED', 'CANCELLED')),
    constraint ck_stock_count_notes check (notes is null or (notes = btrim(notes) and char_length(notes) between 1 and 300 and notes !~ '[[:cntrl:]]')),
    constraint ck_stock_count_posted check ((status = 'POSTED') = (posted_at is not null)),
    constraint ck_stock_count_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null) and (status = 'CANCELLED') = (cancel_reason is not null))
);
create unique index ux_stock_count_idem on stock_count (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_stock_count_list on stock_count (tenant_id, branch_id, doc_date desc);

create table stock_count_line (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    count_id      uuid          not null,
    line_no       integer       not null,
    item_id       uuid          not null,
    batch_id      uuid          not null,
    batch_no      varchar(40)   not null,
    expiry_date   date          not null,
    unit_cost     numeric(18,4) not null default 0,
    system_qty    numeric(18,4) not null,
    counted_qty   numeric(18,4),
    variance_qty  numeric(18,4),
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    constraint fk_stock_count_line foreign key (count_id, tenant_id) references stock_count (id, tenant_id),
    constraint uq_stock_count_line_no unique (count_id, line_no),
    constraint uq_stock_count_line_batch unique (count_id, batch_id),
    constraint ck_stock_count_line_qty check (system_qty >= 0 and (counted_qty is null or counted_qty >= 0))
);
create index ix_stock_count_line_item on stock_count_line (tenant_id, item_id);

alter table stock_count enable row level security;
create policy tenant_isolation on stock_count using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table stock_count_line enable row level security;
create policy tenant_isolation on stock_count_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Counting stock is for the people on the floor; posting the differences into the books is the manager's.
insert into permission (code, description) values
    ('inventory.count.view', 'See stock counts and their differences'),
    ('inventory.count.manage', 'Start a stock count, enter counted quantities and cancel a count'),
    ('inventory.count.post', 'Post a stock count: write its differences into the stock ledger');
insert into role_permission (role, permission_code)
select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role),
       (values ('inventory.count.view'), ('inventory.count.manage'), ('inventory.count.post')) as p(code);
insert into role_permission (role, permission_code) values ('PHARMACIST', 'inventory.count.view'), ('PHARMACIST', 'inventory.count.manage');
