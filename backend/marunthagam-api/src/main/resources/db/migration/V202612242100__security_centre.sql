-- identity: Tenant security centre (/admin/security-center, SEC-12) and login protection (SEC-13): passkeys (WebAuthn) for owners and admins, alerts for a new device or a new network, an optional step-up
-- with a passkey for a risky sign-in, the log of risky events, and the business's security policy. The score's checks are reference data (weights and advice are rows, the test of each is in code).
create table security_check (
    code           varchar(30)  primary key,
    label          varchar(120) not null,
    weight         smallint     not null,
    recommendation varchar(200) not null,
    sort_order     integer      not null unique,
    constraint ck_security_check_code check (code ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_security_check_weight check (weight between 1 and 100)
);
insert into security_check (code, label, weight, recommendation, sort_order) values
    ('ADMIN_PASSKEYS', 'Every owner and administrator has a passkey', 30, 'Register a passkey for each owner and administrator (Security centre, Passkeys).', 1),
    ('STEP_UP', 'A risky sign-in needs a passkey', 20, 'Switch on the passkey check for sign-ins from a new device or network.', 2),
    ('NEW_DEVICE_ALERTS', 'You are told about a new device or network', 10, 'Switch on the alerts for a new device and a new network.', 3),
    ('NO_STALE_USERS', 'Nobody has gone unused for a long time', 15, 'Deactivate people who have not signed in for months (Team and users).', 4),
    ('FEW_ADMINS', 'Few people can manage users', 10, 'Keep the number of people who can manage users small.', 5),
    ('NO_FAILED_STEP_UP', 'No failed passkey check this week', 15, 'Look at the failed passkey checks below: someone may be using a stolen password.', 6);

create table user_passkey (
    id            uuid        primary key,
    tenant_id     uuid        not null references tenant (id),
    user_id       uuid        not null references app_user (id) on delete cascade,
    credential_id bytea       not null,
    public_key    bytea       not null,
    sign_count    bigint      not null default 0,
    label         varchar(60) not null,
    created_at    timestamptz not null,
    last_used_at  timestamptz,
    constraint uq_user_passkey_credential unique (credential_id),
    constraint ck_user_passkey_label check (length(btrim(label)) between 1 and 60),
    constraint ck_user_passkey_count check (sign_count >= 0)
);
create index ix_user_passkey_user on user_passkey (tenant_id, user_id);
alter table user_passkey enable row level security;
create policy tenant_isolation on user_passkey using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- A random challenge for a passkey registration or a step-up sign-in: valid for a few minutes, used once.
create table user_challenge (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    user_id    uuid        not null references app_user (id) on delete cascade,
    kind       varchar(10) not null,
    challenge  bytea       not null,
    expires_at timestamptz not null,
    used_at    timestamptz,
    -- For a step-up: the device and network being proven, remembered only once the passkey answers.
    device_fp    varchar(80),
    device_label varchar(200),
    network      varchar(80),
    constraint ck_user_challenge_kind check (kind in ('REGISTER', 'STEP_UP'))
);
alter table user_challenge enable row level security;
create policy tenant_isolation on user_challenge using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- What a person has signed in from: a device (a hash of the browser's identity) or a network (the IP prefix). Not seen before after the first sign-in = a new device / network.
create table login_seen (
    tenant_id  uuid         not null references tenant (id),
    user_id    uuid         not null references app_user (id) on delete cascade,
    kind       varchar(8)   not null,
    value      varchar(80)  not null,
    label      varchar(200),
    first_seen timestamptz  not null,
    last_seen  timestamptz  not null,
    primary key (user_id, kind, value),
    constraint ck_login_seen_kind check (kind in ('DEVICE', 'NETWORK'))
);
create index ix_login_seen_tenant on login_seen (tenant_id, last_seen desc);
alter table login_seen enable row level security;
create policy tenant_isolation on login_seen using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table login_event (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    user_id    uuid         not null references app_user (id) on delete cascade,
    kind       varchar(16)  not null,
    network    varchar(80),
    device     varchar(200),
    detail     varchar(200),
    at         timestamptz  not null,
    constraint ck_login_event_kind check (kind in ('NEW_DEVICE', 'NEW_NETWORK', 'STEP_UP_ASKED', 'STEP_UP_PASSED', 'STEP_UP_FAILED', 'PASSKEY_ADDED', 'PASSKEY_REMOVED', 'SESSION_ENDED'))
);
create index ix_login_event_tenant on login_event (tenant_id, at desc);
alter table login_event enable row level security;
create policy tenant_isolation on login_event using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The business's policy. Step-up is OFF until the owner turns it on (it needs people to have passkeys first).
create table security_policy (
    tenant_id          uuid        primary key references tenant (id),
    alert_new_device   boolean     not null default true,
    alert_new_network  boolean     not null default true,
    step_up_risky      boolean     not null default false,
    updated_at         timestamptz not null,
    updated_by         uuid,
    version            bigint      not null default 0
);
alter table security_policy enable row level security;
create policy tenant_isolation on security_policy using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('security.centre.view', 'See the security score, who can manage users, sessions, devices and risky events'),
    ('security.centre.manage', 'Change the security policy and sign people out of sessions'),
    ('security.passkey.manage', 'Register and remove your own passkeys');
insert into role_permission (role, permission_code) values
    ('OWNER', 'security.centre.view'), ('OWNER', 'security.centre.manage'), ('OWNER', 'security.passkey.manage'),
    ('ADMIN', 'security.centre.view'), ('ADMIN', 'security.passkey.manage');
