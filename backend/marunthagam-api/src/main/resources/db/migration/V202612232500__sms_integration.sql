-- notification: SMS integration (NTF-04, /admin/integrations/sms). Indian SMS must go through DLT (TRAI): a registered sender header, the business's principal entity id and a registered
-- template for every message. A business records its header and entity id (sms_setting), registers each template it was approved for (sms_template), and every message is rendered from one
-- of them (never free text). sms_log keeps the last results so the page can show status and the last error. The transport (the provider account and key) is deployment configuration.
-- ⚠ The DLT formats and limits are the builder's reading (RESEARCHED_ANSWERS.md, confidence B); the setting is OFF until the owner switches it on.
insert into lookup_option (list_code, code, label, sort_order) values
    ('sms_purpose', 'STOCK_AVAILABLE', 'A medicine a customer asked for is in stock', 1),
    ('sms_purpose', 'PAYMENT_REMINDER', 'Payment reminder', 2),
    ('sms_purpose', 'TEST', 'Test message', 3),
    ('sms_category', 'TRANSACTIONAL', 'Transactional', 1),
    ('sms_category', 'SERVICE_IMPLICIT', 'Service (implicit consent)', 2),
    ('sms_category', 'SERVICE_EXPLICIT', 'Service (explicit consent)', 3),
    ('sms_category', 'PROMOTIONAL', 'Promotional', 4);

create table sms_setting (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    enabled       boolean      not null default false,
    sender_id     varchar(11),
    entity_id     varchar(25),
    last_sent_at  timestamptz,
    last_status   varchar(10),
    last_error    varchar(200),
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint uq_sms_setting_tenant unique (tenant_id),
    constraint ck_sms_setting_sender check (sender_id is null or sender_id ~ '^[A-Z]{3,11}$'),
    constraint ck_sms_setting_entity check (entity_id is null or entity_id ~ '^[0-9]{10,25}$'),
    constraint ck_sms_setting_status check (last_status is null or last_status in ('SENT', 'FAILED')),
    constraint ck_sms_setting_on check (not enabled or (sender_id is not null and entity_id is not null))
);

create table sms_template (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    purpose         varchar(30)  not null,
    name            varchar(60)  not null,
    dlt_template_id varchar(25)  not null,
    category        varchar(20)  not null,
    body            varchar(600) not null,
    active          boolean      not null default true,
    created_at      timestamptz  not null,
    created_by      uuid,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    constraint uq_sms_template_dlt unique (tenant_id, dlt_template_id),
    constraint ck_sms_template_dlt check (dlt_template_id ~ '^[0-9]{10,25}$'),
    constraint ck_sms_template_name check (name = btrim(name) and char_length(name) >= 2),
    constraint ck_sms_template_body check (body = btrim(body) and char_length(body) >= 5 and body !~ '[[:cntrl:]]')
);
-- Only one live template per purpose.
create unique index ux_sms_template_purpose on sms_template (tenant_id, purpose) where active;

create table sms_log (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenant (id),
    purpose     varchar(30) not null,
    template_id uuid,
    sent_to     varchar(20) not null,
    status      varchar(10) not null,
    error       varchar(200),
    created_at  timestamptz not null,
    constraint ck_sms_log_status check (status in ('SENT', 'FAILED'))
);
create index ix_sms_log_recent on sms_log (tenant_id, created_at desc);

alter table sms_setting enable row level security;
create policy tenant_isolation on sms_setting using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sms_template enable row level security;
create policy tenant_isolation on sms_template using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sms_log enable row level security;
create policy tenant_isolation on sms_log using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('notification.sms.view', 'See the SMS integration: sender, templates and recent results'),
    ('notification.sms.manage', 'Set up SMS: sender header, DLT entity, templates, switch on, send a test');
insert into role_permission (role, permission_code) values ('OWNER', 'notification.sms.view'), ('OWNER', 'notification.sms.manage');
