-- ENG-01: what the business sends to customers on WhatsApp, and what happened to each message.
create table crm_message_setting (
    tenant_id            uuid        primary key references tenant (id),
    refill_template      varchar(80),
    refill_days_before   integer     not null default 3,
    refill_auto          boolean     not null default false,
    birthday_template    varchar(80),
    anniversary_template varchar(80),
    greeting_auto        boolean     not null default false,
    updated_at           timestamptz not null,
    updated_by           uuid,
    constraint ck_crm_message_days check (refill_days_before between 0 and 30)
);
create table whatsapp_campaign (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    name       varchar(100) not null,
    template   varchar(80)  not null,
    segment_id uuid,
    created_at timestamptz  not null,
    created_by uuid,
    constraint ck_whatsapp_campaign_name check (length(btrim(name)) > 0)
);
create index ix_whatsapp_campaign_tenant on whatsapp_campaign (tenant_id, created_at desc);
-- One row for each customer and occasion, so nobody is messaged twice for the same thing.
create table crm_message_log (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    party_id    uuid         not null references party (id),
    kind        varchar(12)  not null,
    ref_key     varchar(120) not null,
    campaign_id uuid         references whatsapp_campaign (id),
    status      varchar(8)   not null,
    reason      varchar(200),
    created_at  timestamptz  not null,
    constraint uq_crm_message unique (tenant_id, kind, ref_key, party_id),
    constraint ck_crm_message_kind check (kind in ('REFILL', 'BIRTHDAY', 'ANNIVERSARY', 'FESTIVAL', 'CAMPAIGN')),
    constraint ck_crm_message_status check (status in ('SENT', 'FAILED', 'NOT_SENT'))
);
create index ix_crm_message_tenant on crm_message_log (tenant_id, kind, created_at desc);
alter table crm_message_setting enable row level security;
create policy tenant_isolation on crm_message_setting using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table whatsapp_campaign enable row level security;
create policy tenant_isolation on whatsapp_campaign using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table crm_message_log enable row level security;
create policy tenant_isolation on crm_message_log using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('crm.campaign.manage', 'Set up WhatsApp messages and send campaigns');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.campaign.manage');
