-- purchase: agreed rates per supplier and medicine (PTY-11, /masters/suppliers/[id]/prices). One row = the rate (PTR)
-- the pharmacy has agreed with that supplier for that medicine; the "last rate" is never stored, it is read from the
-- latest posted purchase line. Rate contracts with validity, scheme and discount are PTY-14 (P5) and extend this.
-- The amount is numeric(18,4) like every money column; the CHECK keeps it positive and within what the UI can show.

create table supplier_item_rate (
    id           uuid          primary key,
    tenant_id    uuid          not null references tenant (id),
    party_id     uuid          not null,
    item_id      uuid          not null references item (id),
    agreed_rate  numeric(18,4) not null,
    created_at   timestamptz   not null,
    created_by   uuid,
    updated_at   timestamptz   not null,
    updated_by   uuid,
    version      bigint        not null default 0,
    constraint fk_supplier_item_rate_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_supplier_item_rate_amount check (agreed_rate > 0 and agreed_rate < 10000000000),
    constraint uq_supplier_item_rate unique (tenant_id, party_id, item_id)
);
create index ix_supplier_item_rate_item on supplier_item_rate (tenant_id, item_id);

alter table supplier_item_rate enable row level security;
create policy tenant_isolation on supplier_item_rate using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permissions (seed) ----------
-- PAGES.md: Supplier price list is for OW IM. Reading the list and changing it are separate.
insert into permission (code, description) values
    ('purchase.supplierprice.view', 'See the agreed and last rates of a supplier'),
    ('purchase.supplierprice.manage', 'Set and remove the agreed rate of a medicine for a supplier');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.supplierprice.view'),
    ('OWNER', 'purchase.supplierprice.manage'),
    ('INVENTORY_MANAGER', 'purchase.supplierprice.view'),
    ('INVENTORY_MANAGER', 'purchase.supplierprice.manage');
insert into permission_module (code, label, sort_order) values ('purchase', 'Purchases', 7);
