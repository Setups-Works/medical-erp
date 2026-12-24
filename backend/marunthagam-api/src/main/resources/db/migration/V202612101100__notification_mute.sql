-- notification: who does not get which in-app alert (ADM-04). A row means "off", for one role or for one person;
-- no row means on, so a business that changes nothing gets every alert. The settings are switches: turning one back
-- on deletes its row (the audit log keeps the history).
--
-- ⚠ This task's own choices, Prakalya to confirm: everyone gets every alert by default; the owner and branch manager
-- (notification.rule.manage) choose per role, each person may switch off their own; someone with several roles still
-- gets an alert while any one of them does. In-app is the only channel that delivers alerts today, so there is no
-- channel column yet.

create table notification_mute (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    type_code   varchar(30)  not null references alert_rule_type (code),
    role        varchar(50)  references role (code),
    user_id     uuid         references app_user (id) on delete cascade,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint ck_notification_mute_target check ((role is null) <> (user_id is null))
);
create unique index uq_notification_mute_role on notification_mute (tenant_id, type_code, role) where role is not null;
create unique index uq_notification_mute_user on notification_mute (tenant_id, type_code, user_id) where user_id is not null;

alter table notification_mute enable row level security;
create policy tenant_isolation on notification_mute using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
