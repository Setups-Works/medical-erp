-- identity: the most discount a role may give on a bill (Settings home, PLT-13 "discount limits per role").
--
-- One row per (tenant, role) once somebody sets a cap. A role with no row, or with a null cap, has NO role-level cap.
-- ⚠ Prakalya to confirm: the cap that applies at the counter is min(role cap, item max discount, party max discount)
--   (CALCULATIONS.md §8); anything above it needs an approval (PLT-19). Enforcement belongs to the pricing / sales
--   module, which reads the cap through identity.api.RoleDiscountLimits; this table only stores it.
-- "Clear the cap" sets max_discount_pct to null and keeps the row, so the row's version only ever goes up (a stale
-- screen can't overwrite a change made after a clear).
create table role_discount_limit (
    tenant_id         uuid          not null references tenant (id),
    role              varchar(50)   not null references role (code),
    max_discount_pct  numeric(5, 2),
    created_at        timestamptz   not null,
    created_by        uuid,
    updated_at        timestamptz   not null,
    updated_by        uuid,
    version           bigint        not null default 0,
    primary key (tenant_id, role),
    constraint ck_role_discount_limit_pct check (max_discount_pct is null or max_discount_pct between 0 and 100)
);

alter table role_discount_limit enable row level security;
create policy tenant_isolation on role_discount_limit using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
