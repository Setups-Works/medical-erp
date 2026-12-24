-- notification: the in-app notification centre (NTF-01) and the alert rules (NTF-05).
--
-- A notification belongs to one person (user_id) inside a tenant. Other modules put them there through
-- notification.api.InAppNotifier; nothing here decides WHEN an alert fires (the evaluators come with the data they
-- watch: stock, expiry, credit, licences, devices). Alert rules are per business: on / off and, where it makes sense,
-- a threshold. The rule list is a platform list; a business's choices are rows in alert_rule (none stored = defaults).
--
-- Defaults marked "mine" are this task's own choices; Prakalya (BA) to confirm.

create table notification (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    user_id     uuid         not null references app_user (id),
    kind        varchar(30)  not null,
    severity    varchar(10)  not null default 'INFO',
    title       varchar(120) not null,
    body        varchar(500),
    link        varchar(200),
    read_at     timestamptz,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint ck_notification_kind check (kind ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_notification_severity check (severity in ('INFO', 'WARNING', 'CRITICAL')),
    constraint ck_notification_title check (title = btrim(title) and char_length(title) >= 1),
    constraint ck_notification_body check (body is null or (body = btrim(body) and char_length(body) >= 1)),
    -- An in-app link stays inside the app: a path, never another site.
    constraint ck_notification_link check (link is null or link ~ '^/[A-Za-z0-9/_?=&.#-]{0,199}$'),
    constraint ck_notification_read check (read_at is null or read_at >= created_at)
);

create index ix_notification_user on notification (tenant_id, user_id, created_at desc, id desc);
create index ix_notification_unread on notification (tenant_id, user_id) where read_at is null;

alter table notification enable row level security;
create policy tenant_isolation on notification using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Platform list (no tenant, like onboarding_step): the alert rules a business can switch on or off.
create table alert_rule_type (
    code               varchar(30)   primary key,
    sort_order         integer       not null unique,
    label              varchar(60)   not null,
    description        varchar(200)  not null,
    threshold_unit     varchar(10),
    min_value          integer,
    max_value          integer,
    default_threshold  integer,
    default_enabled    boolean       not null default true,
    constraint ck_alert_rule_type_code check (code ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_alert_rule_type_unit check (threshold_unit is null or threshold_unit in ('DAYS', 'HOURS')),
    -- A rule either has a threshold with its range and default, or none of them.
    constraint ck_alert_rule_type_threshold check (
        (threshold_unit is null and min_value is null and max_value is null and default_threshold is null)
        or (threshold_unit is not null and min_value is not null and max_value is not null
            and min_value >= 0 and max_value >= min_value
            and default_threshold between min_value and max_value))
);

-- ⚠ Defaults and ranges are mine, for Prakalya to confirm (FEATURES.md NTF-05 names the five rules only).
insert into alert_rule_type (code, sort_order, label, description, threshold_unit, min_value, max_value, default_threshold) values
    ('LOW_STOCK', 1, 'Low stock', 'A medicine falls to its reorder level or below.', null, null, null, null),
    ('NEAR_EXPIRY', 2, 'Near expiry', 'A batch with stock is about to expire.', 'DAYS', 1, 365, 90),
    ('CREDIT_OVERDUE', 3, 'Credit overdue', 'A customer''s credit bill is past its due date.', 'DAYS', 1, 365, 1),
    ('LICENCE_EXPIRY', 4, 'Licence expiry', 'A drug licence or FSSAI licence is about to expire.', 'DAYS', 1, 365, 30),
    ('DEVICE_NOT_SYNCED', 5, 'Device not synced', 'A counter device has not synced for a while.', 'HOURS', 1, 720, 24);

create table alert_rule (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    type_code   varchar(30)  not null references alert_rule_type (code),
    enabled     boolean      not null,
    threshold   integer,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint ck_alert_rule_threshold check (threshold is null or threshold >= 0),
    constraint uq_alert_rule_tenant_type unique (tenant_id, type_code)
);

alter table alert_rule enable row level security;
create policy tenant_isolation on alert_rule using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Permissions (ADR-0014). Reading your own notifications needs no permission (it is your own inbox). The alert rules
-- are for OW BM (PAGES.md: notification settings).
insert into permission_module (code, label, sort_order)
    select 'notification', 'Notifications', coalesce(max(sort_order), 0) + 1 from permission_module;

insert into permission (code, description) values
    ('notification.rule.view', 'See the alert rules'),
    ('notification.rule.manage', 'Switch alert rules on or off and set their thresholds');

insert into role_permission (role, permission_code) values
    ('OWNER', 'notification.rule.view'),
    ('OWNER', 'notification.rule.manage'),
    ('BRANCH_MANAGER', 'notification.rule.view'),
    ('BRANCH_MANAGER', 'notification.rule.manage');
