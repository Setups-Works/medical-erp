-- PLT-33 / PLT-34: single sign-on (OIDC, SAML 2.0) and SCIM 2.0 provisioning, per business. Client secrets are sealed with the
-- vault key; SCIM tokens and sign-in attempts are kept only as hashes.
create table sso_config (
    tenant_id       uuid         primary key references tenant (id),
    login_key       varchar(32)  not null,
    protocol        varchar(4)   not null,
    enabled         boolean      not null default false,
    enforced        boolean      not null default false,
    jit             boolean      not null default false,
    default_role    varchar(50)  references role (code),
    allowed_domains varchar(2000) not null default '',
    oidc_issuer     varchar(500),
    oidc_client_id  varchar(300),
    secret_cipher   bytea,
    secret_nonce    bytea,
    secret_key      bytea,
    secret_key_id   varchar(60),
    saml_entity_id  varchar(500),
    saml_sso_url    varchar(500),
    saml_certificate varchar(8000),
    created_at      timestamptz  not null,
    updated_at      timestamptz  not null,
    updated_by      uuid         not null,
    version         bigint       not null default 0,
    constraint uq_sso_login_key unique (login_key),
    constraint ck_sso_protocol check (protocol in ('OIDC', 'SAML')),
    constraint ck_sso_oidc check (protocol <> 'OIDC' or not enabled or (oidc_issuer is not null and oidc_client_id is not null)),
    constraint ck_sso_saml check (protocol <> 'SAML' or not enabled or (saml_entity_id is not null and saml_sso_url is not null and saml_certificate is not null)),
    constraint ck_sso_enforced check (not enforced or enabled),
    constraint ck_sso_jit check (not jit or (default_role is not null and allowed_domains <> ''))
);

-- One row per sign-in started; used once. Only the hash of the state is kept.
create table sso_attempt (
    state_hash    varchar(64)  primary key,
    tenant_id     uuid         not null references tenant (id),
    request_id    varchar(80)  not null,
    nonce         varchar(80),
    code_verifier varchar(128),
    expires_at    timestamptz  not null
);
create index ix_sso_attempt_tenant on sso_attempt (tenant_id, expires_at);

create table scim_token (
    id           uuid        primary key,
    tenant_id    uuid        not null references tenant (id),
    token_hash   varchar(64) not null,
    created_at   timestamptz not null,
    created_by   uuid        not null,
    revoked_at   timestamptz,
    last_used_at timestamptz,
    constraint uq_scim_token_hash unique (token_hash)
);
create index ix_scim_token_tenant on scim_token (tenant_id);

-- The directory's own id for a person it provisioned.
create table scim_link (
    tenant_id   uuid         not null references tenant (id),
    user_id     uuid         not null references app_user (id) on delete cascade,
    external_id varchar(200) not null,
    primary key (tenant_id, user_id)
);

alter table sso_config enable row level security;
create policy tenant_isolation on sso_config using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sso_attempt enable row level security;
create policy tenant_isolation on sso_attempt using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table scim_token enable row level security;
create policy tenant_isolation on scim_token using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table scim_link enable row level security;
create policy tenant_isolation on scim_link using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('security.sso.manage', 'Set up single sign-on and directory provisioning'),
    ('security.sso.breakglass', 'Sign in with a password even when single sign-on is enforced');
insert into role_permission (role, permission_code) values ('OWNER', 'security.sso.manage'), ('OWNER', 'security.sso.breakglass');
