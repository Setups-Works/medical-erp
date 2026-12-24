-- notification: which extra channels an alert also goes out on (ADM-04, "per user, role and channel").
--
-- In-app is always the base channel (notification_mute switches an alert off there). Email, SMS and WhatsApp cost
-- money or need the person's consent, so they are opt-in: a row in notification_channel_choice means "also send this
-- alert by this channel", for one role or for one person. No row = not sent. A channel only delivers when it is
-- available (email: the business switched alert email on and MENO has a mail server; SMS: a provider is configured;
-- WhatsApp: no provider is connected yet, so it never delivers and the page says so).
--
-- ⚠ Builder's choices, Prakalya to confirm: opt-in (default off) for all three; a person gets an alert on a channel
-- when their own row or any of their roles' rows exists and the channel is available.

create table notification_channel (
    code        varchar(10)  primary key,
    sort_order  integer      not null unique,
    label       varchar(30)  not null,
    constraint ck_notification_channel_code check (code ~ '^[A-Z][A-Z_]{1,9}$')
);

insert into notification_channel (code, sort_order, label) values
    ('EMAIL', 1, 'Email'),
    ('SMS', 2, 'SMS'),
    ('WHATSAPP', 3, 'WhatsApp');

create table notification_channel_choice (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    type_code   varchar(30)  not null references alert_rule_type (code),
    channel     varchar(10)  not null references notification_channel (code),
    role        varchar(50)  references role (code),
    user_id     uuid         references app_user (id) on delete cascade,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint ck_notification_channel_choice_target check ((role is null) <> (user_id is null))
);
create unique index uq_notification_channel_choice_role
    on notification_channel_choice (tenant_id, type_code, channel, role) where role is not null;
create unique index uq_notification_channel_choice_user
    on notification_channel_choice (tenant_id, type_code, channel, user_id) where user_id is not null;

alter table notification_channel_choice enable row level security;
create policy tenant_isolation on notification_channel_choice
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
