-- ACC-10 / INT-03 / INT-15: Tally export and Zoho Books sync.
create table zoho_connection (
    id                uuid         primary key,
    tenant_id         uuid         not null references tenant (id),
    organisation_id   varchar(40)  not null,
    client_id         varchar(120) not null,
    secret_ciphertext bytea        not null,
    secret_nonce      bytea        not null,
    wrapped_data_key  bytea        not null,
    wrapping_key_id   varchar(100) not null,
    enabled           boolean      not null default false,
    last_ok_at        timestamptz,
    last_error        varchar(300),
    updated_at        timestamptz  not null,
    updated_by        uuid,
    constraint uq_zoho_connection_tenant unique (tenant_id)
);
create table zoho_synced_voucher (
    tenant_id       uuid        not null references tenant (id),
    voucher_id      uuid        not null,
    zoho_journal_id varchar(60) not null,
    synced_at       timestamptz not null,
    primary key (tenant_id, voucher_id)
);
alter table zoho_connection enable row level security;
create policy tenant_isolation on zoho_connection using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table zoho_synced_voucher enable row level security;
create policy tenant_isolation on zoho_synced_voucher using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('accounting.integration.export', 'Export the books to Tally');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.integration.export'), ('ADMIN', 'accounting.integration.export'), ('ACCOUNTANT', 'accounting.integration.export');
insert into permission (code, description) values ('accounting.integration.manage', 'Connect Zoho Books and sync to it');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.integration.manage');
