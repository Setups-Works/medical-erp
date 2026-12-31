-- catalog: unit conversions (/masters/units/conversions, CAT-17, CAT-05). "1 box = 10 strips", "1 strip = 10 tablets".
-- A conversion says how many of the smaller unit (to_unit) one of the larger unit (from_unit) holds; longer chains
-- (box -> strip -> tablet) are built by following conversions, so the box-to-tablet factor is never stored twice.
-- Builder's rules, Prakalya to confirm: a unit converts into at most one smaller unit (uq_unit_conversion_from), which
-- keeps every chain a single path with one answer; the factor is above 1 (the larger unit holds more than one of the
-- smaller); quantities are numeric(14,3) like every quantity. Chains never loop (checked by the service).
-- Access uses catalog.item.view (read) and catalog.item.manage (change); no permission rows here.

create table unit_conversion (
    id            uuid           primary key,
    tenant_id     uuid           not null references tenant (id),
    from_unit_id  uuid           not null,
    to_unit_id    uuid           not null,
    factor        numeric(14,3)  not null,
    created_at    timestamptz    not null,
    created_by    uuid,
    updated_at    timestamptz    not null,
    updated_by    uuid,
    version       bigint         not null default 0,
    constraint ck_unit_conversion_distinct check (from_unit_id <> to_unit_id),
    constraint ck_unit_conversion_factor check (factor > 1),
    -- Composite keys: both units must belong to the same tenant as the conversion.
    constraint fk_unit_conversion_from foreign key (from_unit_id, tenant_id) references unit (id, tenant_id),
    constraint fk_unit_conversion_to foreign key (to_unit_id, tenant_id) references unit (id, tenant_id),
    constraint uq_unit_conversion_from unique (tenant_id, from_unit_id)
);
create index ix_unit_conversion_to on unit_conversion (tenant_id, to_unit_id);

alter table unit_conversion enable row level security;
create policy tenant_isolation on unit_conversion using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
