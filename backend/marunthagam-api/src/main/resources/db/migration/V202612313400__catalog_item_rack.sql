-- The rack a medicine is kept on, one per branch (CAT-07). Putting it on another rack of the same branch moves it.
-- The rack must belong to the same branch and tenant, which the composite foreign key holds.
alter table rack add constraint uq_rack_id_branch_tenant unique (id, branch_id, tenant_id);

create table item_rack (
    tenant_id   uuid        not null references tenant (id),
    branch_id   uuid        not null,
    item_id     uuid        not null,
    rack_id     uuid        not null,
    updated_at  timestamptz not null,
    updated_by  uuid,
    constraint pk_item_rack primary key (tenant_id, branch_id, item_id),
    constraint fk_item_rack_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint fk_item_rack_rack foreign key (rack_id, branch_id, tenant_id) references rack (id, branch_id, tenant_id)
);
create index ix_item_rack_rack on item_rack (tenant_id, rack_id);

alter table item_rack enable row level security;
create policy tenant_isolation on item_rack using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
