-- NTF-03 / ENG-01 / ADM-01: each business's own WhatsApp Business connection, delivery reports and bill sharing.
create table whatsapp_connection (
    id                uuid         primary key,
    tenant_id         uuid         not null references tenant (id),
    phone_number_id   varchar(40)  not null,
    language          varchar(10)  not null default 'en',
    secret_ciphertext bytea        not null,
    secret_nonce      bytea        not null,
    wrapped_data_key  bytea        not null,
    wrapping_key_id   varchar(100) not null,
    enabled           boolean      not null default false,
    last_ok_at        timestamptz,
    last_error        varchar(300),
    updated_at        timestamptz  not null,
    updated_by        uuid,
    constraint uq_whatsapp_connection_tenant unique (tenant_id)
);
create table whatsapp_delivery (
    tenant_id           uuid         not null references tenant (id),
    provider_message_id varchar(200) not null,
    template            varchar(80)  not null,
    status              varchar(10)  not null,
    updated_at          timestamptz  not null,
    primary key (tenant_id, provider_message_id),
    constraint ck_whatsapp_delivery_status check (status in ('ACCEPTED', 'SENT', 'DELIVERED', 'READ', 'FAILED'))
);
alter table crm_message_setting add column invoice_template varchar(80);
alter table crm_message_log drop constraint ck_crm_message_kind,
    add constraint ck_crm_message_kind
        check (kind in ('REFILL', 'BIRTHDAY', 'ANNIVERSARY', 'FESTIVAL', 'CAMPAIGN', 'INVOICE'));
alter table whatsapp_connection enable row level security;
create policy tenant_isolation on whatsapp_connection using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table whatsapp_delivery enable row level security;
create policy tenant_isolation on whatsapp_delivery using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
