-- MRP revision (INV-19): a price change notified by the manufacturer, from a date, for one batch or every batch of a medicine in
-- all branches. A lower price applies to the stock already on the shelf (NPPA office memorandum 13-04-2016); relabelling is not
-- compulsory, so the lines are the list of packs to relabel. Raising the price of printed stock has no confirmed rule: off by default.

create table mrp_revision (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    item_id         uuid          not null,
    -- Null: every batch of the medicine above the new MRP. Else that batch number and expiry, in every branch.
    batch_no        varchar(40),
    expiry_date     date,
    new_mrp         numeric(18,4) not null,
    new_ptr         numeric(18,4),
    new_pts         numeric(18,4),
    effective_from  date          not null,
    reason          varchar(200)  not null,
    status          varchar(10)   not null default 'SCHEDULED',
    applied_at      timestamptz,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    constraint fk_mrp_revision_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint uq_mrp_revision_id_tenant unique (id, tenant_id),
    constraint ck_mrp_revision_status check (status in ('SCHEDULED', 'APPLIED', 'CANCELLED')),
    constraint ck_mrp_revision_applied check ((status = 'APPLIED') = (applied_at is not null)),
    constraint ck_mrp_revision_batch check ((batch_no is null) = (expiry_date is null)),
    constraint ck_mrp_revision_reason check (length(btrim(reason)) between 3 and 200 and reason !~ '[[:cntrl:]]'),
    constraint ck_mrp_revision_prices check (new_mrp > 0 and new_mrp < 10000000000
        and (new_ptr is null or (new_ptr >= 0 and new_ptr <= new_mrp))
        and (new_pts is null or (new_pts >= 0 and new_pts <= coalesce(new_ptr, new_mrp))))
);
create index ix_mrp_revision_item on mrp_revision (tenant_id, item_id, created_at desc);
create unique index ux_mrp_revision_scheduled on mrp_revision (tenant_id, item_id, coalesce(batch_no, ''), coalesce(expiry_date, date '1900-01-01'))
    where status = 'SCHEDULED';
create index ix_mrp_revision_due on mrp_revision (tenant_id, effective_from) where status = 'SCHEDULED';

create table mrp_revision_line (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    revision_id     uuid          not null,
    batch_id        uuid          not null,
    branch_id       uuid          not null references branch (id),
    batch_no        varchar(40)   not null,
    old_mrp         numeric(18,4) not null,
    old_ptr         numeric(18,4),
    old_pts         numeric(18,4),
    old_selling_rate numeric(18,4),
    new_mrp         numeric(18,4) not null,
    new_ptr         numeric(18,4),
    new_pts         numeric(18,4),
    new_selling_rate numeric(18,4),
    -- What was on hand when the price changed: the packs to relabel.
    qty_on_hand     numeric(18,4) not null,
    -- False: the branch already had this batch at the new MRP, so the row was left alone.
    changed         boolean       not null,
    constraint fk_mrp_revision_line foreign key (revision_id, tenant_id) references mrp_revision (id, tenant_id),
    constraint fk_mrp_revision_line_batch foreign key (batch_id, tenant_id, branch_id) references batch (id, tenant_id, branch_id),
    constraint uq_mrp_revision_line unique (revision_id, batch_id)
);
create index ix_mrp_revision_line_batch on mrp_revision_line (tenant_id, batch_id);

alter table mrp_revision enable row level security;
create policy tenant_isolation on mrp_revision using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table mrp_revision_line enable row level security;
create policy tenant_isolation on mrp_revision_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('inventory.mrp.revise', 'Change the MRP of batches in every branch, from a date');
insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.mrp.revise'),
    ('INVENTORY_MANAGER', 'inventory.mrp.revise');

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code, pattern) values
    ('stock.mrp_increase_allowed', 'BOOLEAN', null, 'false', null, null, 12,
     'Allow raising the MRP of a batch', 'Off: a batch''s MRP can only go down, because packs can''t be sold above the price printed on them. Turn on only to correct a wrong entry or when your adviser confirms it.', 'STOCK', null);
