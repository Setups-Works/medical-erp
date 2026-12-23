-- SEC-03: one data key per business, per vault and per master key. Only the wrapped form is stored.
-- wrapped_key is null once the key is destroyed (crypto-shredding): what it protected can no longer be read.
create table tenant_data_key (
    tenant_id     uuid         not null references tenant (id),
    purpose       varchar(12)  not null,
    master_key_id varchar(90)  not null,
    wrapped_key   bytea,
    created_at    timestamptz  not null default now(),
    destroyed_at  timestamptz,
    primary key (tenant_id, purpose, master_key_id),
    constraint ck_tenant_data_key_purpose check (purpose in ('FIELD', 'PATIENT', 'BANK')),
    constraint ck_tenant_data_key_destroyed check ((wrapped_key is null) = (destroyed_at is not null))
);
alter table tenant_data_key enable row level security;
create policy tenant_isolation on tenant_data_key using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
