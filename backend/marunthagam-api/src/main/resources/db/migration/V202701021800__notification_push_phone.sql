-- notification: phones that get a push (MF-07). One row per signed-in phone: session_id is the sign-in's refresh-token
-- family (auth), so the row goes when that session is signed out. No foreign key: the family is a group of rows, and it
-- belongs to another module. A phone has one push address at a time, for the person who signed in last, across businesses.
create table push_phone (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenant (id),
    user_id      uuid         not null references app_user (id) on delete cascade,
    session_id   uuid         not null,
    token        varchar(200) not null,
    platform     varchar(10)  not null,
    last_seen_at timestamptz  not null,
    -- The provider's receipt for one message, read later: only then it says that the phone is gone.
    ticket_id    varchar(100),
    ticket_at    timestamptz,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null default 0,
    constraint uq_push_phone_session unique (session_id),
    constraint uq_push_phone_token unique (token),
    constraint ck_push_phone_platform check (platform in ('IOS', 'ANDROID')),
    constraint ck_push_phone_token check (token ~ '^Expo(nent)?PushToken\[[A-Za-z0-9_-]{10,150}\]$'),
    constraint ck_push_phone_ticket check ((ticket_id is null) = (ticket_at is null))
);
create index ix_push_phone_tenant_user on push_phone (tenant_id, user_id);
create index ix_push_phone_ticket on push_phone (ticket_at) where ticket_at is not null;

alter table push_phone enable row level security;
create policy tenant_isolation on push_phone using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- What a push says, per kind of notice (platform list, no tenant). It shows on a locked phone and passes through the
-- provider, so it names the kind of thing only: never a person, medicine, bill or amount. A kind without a row gets OTHER.
create table push_text (
    kind  varchar(30) primary key,
    title varchar(60) not null,
    constraint ck_push_text_kind check (kind ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_push_text_title check (title = btrim(title) and title <> '' and title !~ '[0-9{}]')
);
insert into push_text (kind, title) values
    ('OTHER', 'You have a new alert'),
    ('APPROVAL_REQUEST', 'An approval is waiting'),
    ('APPROVAL_DECISION', 'Your request was answered'),
    ('LOW_STOCK', 'Stock is running low'),
    ('NEAR_EXPIRY', 'Stock is close to expiry'),
    ('CREDIT_OVERDUE', 'A payment is overdue'),
    ('OFFLINE_CREDIT', 'A credit bill needs a look'),
    ('PAYMENT_DUE', 'A payment is due'),
    ('CHEQUE_BOUNCED', 'A cheque bounced'),
    ('LICENCE_EXPIRY', 'A licence needs attention'),
    ('DEVICE_NOT_SYNCED', 'A device has not synced'),
    ('OFFLINE_BILL_QUARANTINED', 'An offline bill needs a look'),
    ('FRAUD_ALERT', 'A new fraud alert'),
    ('BULK_EXPORT', 'A large export was made'),
    ('WHATSAPP_CAP', 'WhatsApp use is near its limit');
