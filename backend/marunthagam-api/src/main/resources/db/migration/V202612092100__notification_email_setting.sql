-- notification: the email channel's settings for a business (NTF-02, page /admin/notifications/email).
--
-- One row per business, stored only once the owner saves something; none stored = email is OFF and every kind of
-- email is allowed once it is switched on. The kinds (invoices, reports, alerts) are columns, not rows: the list is
-- fixed by the feature name. Nothing here sends email: it holds what the business allows, for the senders that come
-- with the invoice, report and alert features to read. The SMTP server itself is deployment configuration (MENO_MAIL_*).
--
-- ⚠ The defaults and limits below are this task's own choices; Prakalya (BA) to confirm.

create table email_setting (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    enabled          boolean       not null default false,
    sender_name      varchar(60),
    reply_to         varchar(254),
    invoices_enabled boolean       not null default true,
    reports_enabled  boolean       not null default true,
    alerts_enabled   boolean       not null default true,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint uq_email_setting_tenant unique (tenant_id),
    -- The name goes into the From header: no angle brackets, quotes, commas, @ or control characters, so it can
    -- never smuggle in another address or header.
    constraint ck_email_setting_sender_name check (sender_name is null
        or (sender_name = btrim(sender_name) and char_length(sender_name) >= 2 and sender_name ~ '^[^<>"@,;:[:cntrl:]]+$')),
    constraint ck_email_setting_reply_to check (reply_to is null
        or (reply_to = lower(btrim(reply_to)) and reply_to ~ '^[a-z0-9._%+-]+@[a-z0-9-]+(\.[a-z0-9-]+)+$'))
);

alter table email_setting enable row level security;
create policy tenant_isolation on email_setting using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('notification.email.view', 'See the email notification settings'),
    ('notification.email.manage', 'Switch email notifications on or off and choose what is emailed');

insert into role_permission (role, permission_code) values
    ('OWNER', 'notification.email.view'),
    ('OWNER', 'notification.email.manage');
