-- SEC-06 Privileged access management (/platform/privileged-access, ADR-0020 staff realm).
-- MENO-wide tables (no tenant_id): only the platform realm (or the system context, for sign-in) reads or writes them.
-- Hardware-key (WebAuthn / FIDO2) credentials, just-in-time elevation with approval and expiry, two-person approval for
-- destructive actions, and a break-glass account whose every use raises an alert.
-- Switches and limits are rows, not code. Enforcement of MFA, elevation and the two-person rule ships OFF (builder's
-- rules, confidence C in RESEARCHED_ANSWERS R-69): staff switch each on once everyone has a key.

create table privileged_setting (
    code        varchar(40)  primary key,
    label       varchar(140) not null,
    int_value   int          not null,
    unit        varchar(20)  not null,
    updated_at  timestamptz  not null default now(),
    updated_by  uuid,
    version     bigint       not null default 1,
    constraint ck_privileged_setting_code check (code ~ '^[a-z][a-z0-9_]{2,39}$'),
    constraint ck_privileged_setting_value check (int_value between 0 and 100000),
    constraint ck_privileged_setting_flag check (unit <> 'on/off' or int_value in (0, 1))
);
insert into privileged_setting (code, label, int_value, unit) values
    ('mfa_required',               'Staff must sign in with a hardware key',                       0,    'on/off'),
    ('elevation_enforced',         'Privileged actions need an approved elevation',                0,    'on/off'),
    ('two_person_enforced',        'Destructive actions need a second person''s approval',         0,    'on/off'),
    ('elevation_default_minutes',  'Length offered when asking for elevation',                     60,   'minutes'),
    ('elevation_max_minutes',      'Longest elevation an approver may grant',                      480,  'minutes'),
    ('request_valid_minutes',      'A pending request lapses after',                               1440, 'minutes'),
    ('approval_valid_minutes',     'An approved two-person request can be used for',               60,   'minutes'),
    ('break_glass_minutes',        'Length of a break-glass session',                              30,   'minutes'),
    ('mfa_challenge_seconds',      'Time to touch the key after the challenge is issued',          300,  'seconds');

-- What can be gated. Each row names a staff permission, so the gate checks the action, never a role name.
create table privileged_action (
    code                varchar(40)  primary key,
    label               varchar(120) not null,
    permission_code     varchar(80)  not null references platform_permission (code),
    destructive         boolean      not null default false,
    elevation_required  boolean      not null default true,
    two_person          boolean      not null default false,
    sort_order          int          not null unique,
    updated_at          timestamptz  not null default now(),
    updated_by          uuid,
    version             bigint       not null default 1,
    constraint ck_privileged_action_code check (code ~ '^[A-Z][A-Z_]{1,39}$'),
    constraint ck_privileged_action_dual check (not two_person or destructive)
);

insert into platform_permission (code, label, sort_order) values
    ('platform.privileged.view',    'See privileged access: requests, approvals, keys, break-glass log', 760),
    ('platform.privileged.request', 'Ask for elevation or a second person''s approval',         770),
    ('platform.privileged.approve', 'Approve or deny elevation and two-person requests',                 780),
    ('platform.privileged.manage',  'Change the switches, break-glass accounts and others'' keys',       790);

insert into privileged_action (code, label, permission_code, destructive, elevation_required, two_person, sort_order) values
    ('TENANT_SUSPEND',  'Suspend a business',                  'platform.customer.manage', true,  true, true,  10),
    ('TENANT_RESUME',   'Resume a business',                   'platform.customer.manage', false, true, false, 20),
    ('SUPPORT_SESSION', 'Open a read-only support session',    'platform.support.start',   false, true, false, 30);

-- Existing staff who manage security keep full control; staff who manage businesses may ask and see.
insert into platform_user_permission (user_id, permission_code)
    select user_id, p.code from platform_user_permission
    cross join (values ('platform.privileged.view'), ('platform.privileged.request'),
                       ('platform.privileged.approve'), ('platform.privileged.manage')) as p (code)
    where permission_code = 'platform.security.manage'
    on conflict do nothing;

-- A break-glass account is a staff row flagged break_glass. It cannot sign in the normal way.
alter table platform_user add column break_glass boolean not null default false;

create table platform_security_key (
    id             uuid         primary key,
    user_id        uuid         not null references platform_user (id),
    credential_id  bytea        not null,
    public_key     bytea        not null,
    sign_count     bigint       not null default 0,
    label          varchar(60)  not null,
    created_at     timestamptz  not null,
    last_used_at   timestamptz,
    revoked_at     timestamptz,
    revoked_by     uuid,
    version        bigint       not null default 1,
    constraint ck_platform_security_key_label check (length(trim(label)) between 1 and 60),
    constraint ck_platform_security_key_count check (sign_count >= 0),
    constraint ck_platform_security_key_cred check (length(credential_id) between 16 and 1023)
);
create unique index ux_platform_security_key_cred on platform_security_key (credential_id);
create index ix_platform_security_key_user on platform_security_key (user_id) where revoked_at is null;

create table platform_mfa_challenge (
    id          uuid         primary key,
    user_id     uuid         not null references platform_user (id),
    kind        varchar(10)  not null,
    challenge   bytea        not null,
    expires_at  timestamptz  not null,
    used_at     timestamptz,
    constraint ck_platform_mfa_challenge_kind check (kind in ('SIGN_IN', 'REGISTER'))
);
create index ix_platform_mfa_challenge_expiry on platform_mfa_challenge (expires_at);

-- JIT elevation. The approver is never the requester (a CHECK, not only a service rule).
create table privileged_elevation (
    id               uuid          primary key,
    requested_by     uuid          not null references platform_user (id),
    action_code      varchar(40)   not null references privileged_action (code),
    reason           varchar(300)  not null,
    minutes          int           not null,
    status           varchar(10)   not null default 'PENDING',
    requested_at     timestamptz   not null,
    decided_by       uuid          references platform_user (id),
    decided_at       timestamptz,
    decision_note    varchar(300),
    starts_at        timestamptz,
    expires_at       timestamptz,
    revoked_by       uuid,
    version          bigint        not null default 1,
    constraint ck_privileged_elevation_status check (status in ('PENDING', 'APPROVED', 'DENIED', 'CANCELLED', 'REVOKED')),
    constraint ck_privileged_elevation_reason check (length(trim(reason)) between 10 and 300),
    constraint ck_privileged_elevation_minutes check (minutes between 5 and 10080),
    constraint ck_privileged_elevation_two_people check (decided_by is null or decided_by <> requested_by or status in ('CANCELLED')),
    constraint ck_privileged_elevation_window check ((status in ('APPROVED', 'REVOKED') and starts_at is not null and expires_at > starts_at)
        or status not in ('APPROVED'))
);
create index ix_privileged_elevation_status on privileged_elevation (status, requested_at desc);
create index ix_privileged_elevation_user on privileged_elevation (requested_by, action_code, expires_at desc);

-- Two-person rule: B approves what A asked for; A then performs it once, within approval_valid_minutes.
create table privileged_approval (
    id             uuid          primary key,
    requested_by   uuid          not null references platform_user (id),
    action_code    varchar(40)   not null references privileged_action (code),
    subject_id     uuid          not null,
    subject_label  varchar(160)  not null,
    reason         varchar(300)  not null,
    status         varchar(10)   not null default 'PENDING',
    requested_at   timestamptz   not null,
    decided_by     uuid          references platform_user (id),
    decided_at     timestamptz,
    decision_note  varchar(300),
    valid_until    timestamptz,
    used_at        timestamptz,
    version        bigint        not null default 1,
    constraint ck_privileged_approval_status check (status in ('PENDING', 'APPROVED', 'DENIED', 'CANCELLED', 'USED')),
    constraint ck_privileged_approval_reason check (length(trim(reason)) between 10 and 300),
    constraint ck_privileged_approval_two_people check (decided_by is null or decided_by <> requested_by),
    constraint ck_privileged_approval_used check ((status = 'USED') = (used_at is not null))
);
create index ix_privileged_approval_status on privileged_approval (status, requested_at desc);
create index ix_privileged_approval_subject on privileged_approval (requested_by, action_code, subject_id);

create table break_glass_event (
    id            uuid          primary key,
    user_id       uuid          not null references platform_user (id),
    at            timestamptz   not null,
    ip            varchar(45),
    reason        varchar(300)  not null,
    expires_at    timestamptz   not null,
    reviewed_by   uuid          references platform_user (id),
    reviewed_at   timestamptz,
    review_note   varchar(300),
    version       bigint        not null default 1,
    constraint ck_break_glass_reason check (length(trim(reason)) between 10 and 300),
    constraint ck_break_glass_review check ((reviewed_by is null) = (reviewed_at is null)),
    constraint ck_break_glass_reviewer check (reviewed_by is null or reviewed_by <> user_id)
);
create index ix_break_glass_event_at on break_glass_event (at desc);

-- The alert on use: a detection rule (data, like the others) so the alert shows on /platform/security too.
insert into security_detection_rule (code, label, description, source, match, measure, group_by, threshold, window_minutes,
                                     outside_from, outside_to, severity, sort_order) values
    ('BREAK_GLASS', 'Break-glass sign-in', 'The emergency staff account was used.', 'EVENT', 'BREAK_GLASS', 'COUNT', 'USER', 1, 60, null, null, 'CRITICAL', 70);

-- Row-level security: platform realm and the system context only.
alter table privileged_setting enable row level security;
create policy platform_only on privileged_setting using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table privileged_action enable row level security;
create policy platform_only on privileged_action using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table platform_security_key enable row level security;
create policy platform_only on platform_security_key using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table platform_mfa_challenge enable row level security;
create policy platform_only on platform_mfa_challenge using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table privileged_elevation enable row level security;
create policy platform_only on privileged_elevation using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table privileged_approval enable row level security;
create policy platform_only on privileged_approval using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table break_glass_event enable row level security;
create policy platform_only on break_glass_event using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
