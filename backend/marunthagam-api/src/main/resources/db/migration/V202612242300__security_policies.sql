-- identity: Tenant security policies (/admin/security, PLT-35) and field protection (PLT-36). The business sets its password rules, which roles must use a passkey, how long a session may sit idle and last, and
-- whether counter billing needs a registered device. Customer and supplier PAN is sealed (envelope encryption) and masked for people without security.data.unmask; key_rotation records every move of the wrapped data keys
-- under the active key (yearly, or when a key is retired).
create table tenant_security_policy (
    tenant_id             uuid         primary key references tenant (id),
    min_password_length   smallint     not null,
    require_upper         boolean      not null default false,
    require_lower         boolean      not null default false,
    require_digit         boolean      not null default false,
    require_symbol        boolean      not null default false,
    -- Minutes of silence after which a refresh is refused (0 = no limit).
    idle_minutes          integer      not null default 0,
    -- Hours a sign-in may last in all, however busy (0 = no limit).
    session_max_hours     integer      not null default 0,
    -- Roles that must sign in with a passkey; those without one have mfa_grace_days to register it.
    mfa_roles             jsonb        not null default '[]'::jsonb,
    mfa_grace_days        smallint     not null default 7,
    mfa_enforced_from     timestamptz,
    -- Counter billing is accepted only from a registered, active device.
    bind_counter_devices  boolean      not null default false,
    updated_at            timestamptz  not null,
    updated_by            uuid,
    version               bigint       not null default 0,
    constraint ck_tsp_length check (min_password_length between 8 and 128),
    constraint ck_tsp_idle check (idle_minutes = 0 or idle_minutes between 5 and 1440),
    constraint ck_tsp_session check (session_max_hours = 0 or session_max_hours between 1 and 720),
    constraint ck_tsp_mfa_roles check (jsonb_typeof(mfa_roles) = 'array'),
    constraint ck_tsp_grace check (mfa_grace_days between 0 and 30)
);
alter table tenant_security_policy enable row level security;
create policy tenant_isolation on tenant_security_policy using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

alter table party
    add column pan_ciphertext bytea,
    add column pan_nonce      bytea,
    add column pan_wrapped_key bytea,
    add column pan_key_id     varchar(100),
    add column pan_last4      char(4),
    add constraint ck_party_pan_vault check ((pan_ciphertext is null) = (pan_nonce is null) and (pan_nonce is null) = (pan_wrapped_key is null) and (pan_wrapped_key is null) = (pan_key_id is null)
        and (pan_ciphertext is null or (pan is null and pan_last4 is not null)));

create table key_rotation (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    vault         varchar(20)  not null,
    active_key_id varchar(100) not null,
    rows_moved    integer      not null,
    status        varchar(8)   not null,
    message       varchar(200),
    started_by    uuid,
    at            timestamptz  not null,
    constraint ck_key_rotation_vault check (vault ~ '^[A-Z][A-Z_]{1,19}$'),
    constraint ck_key_rotation_status check (status in ('DONE', 'FAILED')),
    constraint ck_key_rotation_rows check (rows_moved >= 0)
);
create index ix_key_rotation_tenant on key_rotation (tenant_id, at desc);
alter table key_rotation enable row level security;
create policy tenant_isolation on key_rotation using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('security.policy.view', 'See the business''s security policies and how its sensitive fields are protected'),
    ('security.policy.manage', 'Change the password rules, passkey rule, session limits and counter device binding'),
    ('security.keys.manage', 'Seal sensitive fields and move them under the active key (key rotation)'),
    ('security.data.unmask', 'See full PAN numbers (others see them masked)');
insert into role_permission (role, permission_code) values
    ('OWNER', 'security.policy.view'), ('OWNER', 'security.policy.manage'), ('OWNER', 'security.keys.manage'), ('OWNER', 'security.data.unmask'),
    ('ADMIN', 'security.policy.view'), ('ACCOUNTANT', 'security.data.unmask');
