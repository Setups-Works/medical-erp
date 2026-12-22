-- notification: WhatsApp usage and cost (/admin/integrations/whatsapp/usage, NTF-08). Every WhatsApp message the system sends (or refuses because the month's cap is reached) is one row of whatsapp_message with its
-- Meta category and its cost at the rate then in force; the business lists its templates and their approval status (whatsapp_template), the per-message rates its provider charges (whatsapp_rate, effective
-- dated: the published India rates disagree between sources, RESEARCHED_ANSWERS.md, so none is built in), and a monthly cap with an alert (whatsapp_cap).
create table whatsapp_template (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    name             varchar(80)  not null,
    language         varchar(10)  not null,
    category         varchar(14)  not null,
    status           varchar(10)  not null,
    rejection_reason varchar(200),
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null default 0,
    constraint uq_whatsapp_template unique (tenant_id, name, language),
    constraint ck_whatsapp_template_name check (name ~ '^[a-z0-9_]{1,80}$'),
    constraint ck_whatsapp_template_language check (language ~ '^[a-z]{2}(_[A-Z]{2})?$'),
    constraint ck_whatsapp_template_category check (category in ('UTILITY', 'MARKETING', 'AUTHENTICATION', 'SERVICE')),
    constraint ck_whatsapp_template_status check (status in ('DRAFT', 'PENDING', 'APPROVED', 'REJECTED', 'PAUSED')),
    constraint ck_whatsapp_template_reason check (rejection_reason is null or (status = 'REJECTED' and length(btrim(rejection_reason)) between 1 and 200))
);
alter table whatsapp_template enable row level security;
create policy tenant_isolation on whatsapp_template using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table whatsapp_rate (
    tenant_id      uuid          not null references tenant (id),
    category       varchar(14)   not null,
    effective_from date          not null,
    rate           numeric(18,4) not null,
    created_at     timestamptz   not null,
    created_by     uuid,
    primary key (tenant_id, category, effective_from),
    constraint ck_whatsapp_rate_category check (category in ('UTILITY', 'MARKETING', 'AUTHENTICATION', 'SERVICE')),
    constraint ck_whatsapp_rate_rate check (rate >= 0 and rate <= 1000)
);
alter table whatsapp_rate enable row level security;
create policy tenant_isolation on whatsapp_rate using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table whatsapp_message (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    branch_id     uuid,
    template_name varchar(80)   not null,
    category      varchar(14)   not null,
    -- Only the last four digits of the number are kept.
    to_masked     varchar(20)   not null,
    status        varchar(8)    not null,
    reason        varchar(200),
    cost          numeric(18,4) not null default 0,
    sent_at       timestamptz   not null,
    constraint ck_whatsapp_message_category check (category in ('UTILITY', 'MARKETING', 'AUTHENTICATION', 'SERVICE')),
    constraint ck_whatsapp_message_status check (status in ('SENT', 'FAILED', 'BLOCKED')),
    constraint ck_whatsapp_message_cost check (cost >= 0 and (status = 'SENT' or cost = 0))
);
create index ix_whatsapp_message_tenant_time on whatsapp_message (tenant_id, sent_at desc);
alter table whatsapp_message enable row level security;
create policy tenant_isolation on whatsapp_message using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table whatsapp_cap (
    tenant_id        uuid          primary key references tenant (id),
    monthly_messages integer       not null default 0,
    monthly_cost     numeric(18,4) not null default 0,
    alert_percent    smallint      not null default 80,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint ck_whatsapp_cap_messages check (monthly_messages between 0 and 10000000),
    constraint ck_whatsapp_cap_cost check (monthly_cost >= 0 and monthly_cost <= 100000000),
    constraint ck_whatsapp_cap_alert check (alert_percent between 1 and 100)
);
alter table whatsapp_cap enable row level security;
create policy tenant_isolation on whatsapp_cap using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- One alert per level per month (the business is told once when usage reaches the alert percent, once at the cap).
create table whatsapp_cap_alert (
    tenant_id uuid        not null references tenant (id),
    month     date        not null,
    level     varchar(6)  not null,
    at        timestamptz not null,
    primary key (tenant_id, month, level),
    constraint ck_whatsapp_cap_alert_level check (level in ('ALERT', 'LIMIT'))
);
alter table whatsapp_cap_alert enable row level security;
create policy tenant_isolation on whatsapp_cap_alert using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('notification.whatsapp.view', 'See WhatsApp usage, cost, templates and the monthly cap'),
    ('notification.whatsapp.manage', 'Record templates and their status, set the per-message rates and the monthly cap');
insert into role_permission (role, permission_code) values
    ('OWNER', 'notification.whatsapp.view'), ('OWNER', 'notification.whatsapp.manage');
