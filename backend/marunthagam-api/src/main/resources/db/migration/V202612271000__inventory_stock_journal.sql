-- inventory: stock journal (IJX-02, /inventory/stock-journal): convert or repack stock, for example bulk into loose packs.
-- A journal takes from batches the branch holds and puts into batches it makes, in one transaction, through ledger rows only
-- (JOURNAL_OUT / JOURNAL_IN). It is never edited; a wrong one is reversed with opposite rows.

alter table inventory_movement drop constraint ck_inventory_movement_type;
alter table inventory_movement add constraint ck_inventory_movement_type check (movement_type in ('PURCHASE', 'SALE', 'SALES_RETURN',
    'PURCHASE_RETURN', 'EXPIRY_RETURN', 'TRANSFER_OUT', 'TRANSFER_IN', 'ADJUSTMENT', 'OPENING', 'COUNT', 'VOUCHER_IN', 'VOUCHER_OUT',
    'JOURNAL_IN', 'JOURNAL_OUT'));

insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'SJ', 'Stock journal', 33);

create table stock_journal (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null references branch (id),
    fy_id            uuid          not null references financial_year (id),
    doc_no           varchar(40)   not null,
    doc_date         date          not null,
    notes            varchar(300),
    status           varchar(10)   not null default 'POSTED',
    idempotency_key  uuid,
    reversed_at      timestamptz,
    reversed_by      uuid,
    reverse_reason   varchar(200),
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint uq_stock_journal_id_tenant unique (id, tenant_id),
    constraint uq_stock_journal_no unique (tenant_id, branch_id, fy_id, doc_no),
    constraint ck_stock_journal_status check (status in ('POSTED', 'REVERSED')),
    constraint ck_stock_journal_notes check (notes is null or (notes = btrim(notes) and char_length(notes) between 1 and 300 and notes !~ '[[:cntrl:]]')),
    constraint ck_stock_journal_reversed check ((status = 'REVERSED') = (reversed_at is not null) and (status = 'REVERSED') = (reverse_reason is not null))
);
create unique index ux_stock_journal_idem on stock_journal (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_stock_journal_list on stock_journal (tenant_id, branch_id, doc_date desc);

create table stock_journal_line (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    journal_id  uuid          not null,
    side        varchar(3)    not null,
    line_no     integer       not null,
    item_id     uuid          not null,
    batch_id    uuid          not null,
    batch_no    varchar(40)   not null,
    expiry_date date          not null,
    mrp         numeric(18,4) not null,
    unit_cost   numeric(18,4) not null,
    qty         numeric(18,4) not null,
    created_at  timestamptz   not null,
    created_by  uuid,
    constraint fk_stock_journal_line foreign key (journal_id, tenant_id) references stock_journal (id, tenant_id),
    constraint uq_stock_journal_line_no unique (journal_id, side, line_no),
    constraint uq_stock_journal_line_batch unique (journal_id, batch_id),
    constraint ck_stock_journal_line_side check (side in ('OUT', 'IN')),
    constraint ck_stock_journal_line_qty check (qty > 0),
    constraint ck_stock_journal_line_money check (mrp >= 0 and unit_cost >= 0)
);
create index ix_stock_journal_line_item on stock_journal_line (tenant_id, item_id);

alter table stock_journal enable row level security;
create policy tenant_isolation on stock_journal using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table stock_journal_line enable row level security;
create policy tenant_isolation on stock_journal_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('inventory.journal.view', 'See stock journals'),
    ('inventory.journal.manage', 'Post and reverse stock journals');
insert into role_permission (role, permission_code)
select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role),
       (values ('inventory.journal.view'), ('inventory.journal.manage')) as p(code);
