-- purchase: reorder management (/inventory/reorder, PUR-11, MKT-01, PUR-17; CAT-08 levels already exist).
-- Suggestions are computed on read (CALCULATIONS.md section 17); only the short book is stored.
-- ⚠ Defaults (lead time 7 days, cover 15 days) and who may do this are the builder's choices, Prakalya to confirm.

create table short_book_entry (
    id                uuid          primary key,
    tenant_id         uuid          not null references tenant (id),
    branch_id         uuid          not null references branch (id),
    item_id           uuid          not null,
    qty               numeric(14,3),
    note              varchar(200),
    status            varchar(10)   not null default 'OPEN',
    purchase_order_id uuid          references purchase_order (id),
    created_at        timestamptz   not null,
    created_by        uuid,
    updated_at        timestamptz   not null,
    updated_by        uuid,
    version           bigint        not null default 0,
    constraint fk_short_book_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_short_book_qty check (qty is null or (qty > 0 and qty < 10000000000)),
    constraint ck_short_book_note check (note is null or (note = btrim(note) and char_length(note) >= 1)),
    constraint ck_short_book_status check (status in ('OPEN', 'ORDERED', 'CLOSED')),
    constraint ck_short_book_order check (purchase_order_id is null or status = 'ORDERED')
);
-- One open entry per medicine and branch.
create unique index ux_short_book_open on short_book_entry (tenant_id, branch_id, item_id) where status = 'OPEN';
create index ix_short_book_tenant_branch on short_book_entry (tenant_id, branch_id, status, created_at desc);
alter table short_book_entry enable row level security;
create policy tenant_isolation on short_book_entry using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('purchase.reorder.view', 'See reorder suggestions and the short book'),
    ('purchase.reorder.manage', 'Add to the short book, close entries and order from suggestions');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.reorder.view'), ('OWNER', 'purchase.reorder.manage'),
    ('BRANCH_MANAGER', 'purchase.reorder.view'), ('BRANCH_MANAGER', 'purchase.reorder.manage'),
    ('INVENTORY_MANAGER', 'purchase.reorder.view'), ('INVENTORY_MANAGER', 'purchase.reorder.manage');

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code)
select v.key, 'INTEGER', null, v.def, v.min, v.max,
       (select coalesce(max(sort_order), 0) from setting_definition) + v.n, v.label, v.help, 'STOCK'
  from (values
    ('reorder.velocity_days', '30', 1, 365, 1, 'Sales window for reorder suggestions (days)',
     'Average daily sale is the units sold in this many days divided by the days.'),
    ('reorder.lead_time_days', '7', 0, 180, 2, 'Supplier lead time (days)',
     'How long a purchase order takes to arrive. The reorder point covers this many days of sales.'),
    ('reorder.cover_days', '15', 1, 180, 3, 'Stock to hold after delivery (days)',
     'A suggested order tops stock up to the reorder point plus this many days of sales.')
  ) as v (key, def, min, max, n, label, help);
