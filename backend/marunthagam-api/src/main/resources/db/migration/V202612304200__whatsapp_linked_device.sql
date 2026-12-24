-- notification: a business may send WhatsApp through Meta's Cloud API or through its own phone linked as a device
-- (the same way WhatsApp Web is linked; the whatsapp-gateway service holds the session, encrypted, never this database).
-- The linked way is unofficial, so it records who accepted that risk and carries its own daily limit. See ADR-0032.
create table whatsapp_channel (
    tenant_id  uuid        primary key references tenant (id),
    provider   varchar(14) not null,
    updated_at timestamptz not null,
    updated_by uuid,
    constraint ck_whatsapp_channel_provider check (provider in ('CLOUD_API', 'LINKED_DEVICE'))
);
alter table whatsapp_channel enable row level security;
create policy tenant_isolation on whatsapp_channel using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table whatsapp_linked_device (
    id               uuid        primary key,
    tenant_id        uuid        not null references tenant (id),
    status           varchar(12) not null,
    -- Only the last four digits of the linked number are kept.
    phone_last4      varchar(4),
    daily_limit      integer     not null,
    risk_accepted_at timestamptz not null,
    risk_accepted_by uuid,
    connected_at     timestamptz,
    last_error       varchar(300),
    updated_at       timestamptz not null,
    updated_by       uuid,
    constraint uq_whatsapp_linked_device_tenant unique (tenant_id),
    constraint ck_whatsapp_linked_device_status check (status in ('DISCONNECTED', 'PAIRING', 'CONNECTED', 'LOGGED_OUT')),
    constraint ck_whatsapp_linked_device_phone check (phone_last4 is null or phone_last4 ~ '^[0-9]{4}$'),
    constraint ck_whatsapp_linked_device_limit check (daily_limit between 1 and 2000)
);
alter table whatsapp_linked_device enable row level security;
create policy tenant_isolation on whatsapp_linked_device using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- A linked phone sends plain text, so the business writes what each template says ({{1}}, {{2}} are filled in).
alter table whatsapp_template add column body varchar(1024),
    add constraint ck_whatsapp_template_body check (body is null or length(btrim(body)) between 1 and 1024);
