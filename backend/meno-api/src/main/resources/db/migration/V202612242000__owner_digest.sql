-- reporting: Owner daily digest (/admin/notifications/digest, NTF-07). At an hour of the evening (India time) the business's own summary of the day (sales, collections, purchases, cash, low stock, near expiry,
-- overdue, exceptions) is sent to the email addresses and WhatsApp numbers the owner chose. owner_digest is the one setting row per business; owner_digest_run is the send log.
create table owner_digest_section (
    code       varchar(20) primary key,
    label      varchar(60) not null,
    sort_order integer     not null unique,
    constraint ck_owner_digest_section_code check (code ~ '^[A-Z][A-Z_]{1,19}$')
);
insert into owner_digest_section (code, label, sort_order) values
    ('SALES', 'Sales', 1), ('COLLECTIONS', 'Collections', 2), ('PURCHASES', 'Purchases', 3), ('CASH', 'Cash and bank balance', 4),
    ('LOW_STOCK', 'Low stock', 5), ('NEAR_EXPIRY', 'Near expiry', 6), ('OVERDUE', 'Overdue from customers', 7), ('EXCEPTIONS', 'Exceptions', 8);

create table owner_digest (
    tenant_id     uuid         primary key references tenant (id),
    enabled       boolean      not null default false,
    -- The hour (0 to 23, India time) from which the day's digest is sent; sent once a day.
    send_hour     smallint     not null default 20,
    sections      jsonb        not null,
    via_email     boolean      not null default true,
    email_to      jsonb        not null default '[]'::jsonb,
    via_whatsapp  boolean      not null default false,
    -- E.164 (+91...) numbers.
    whatsapp_to   jsonb        not null default '[]'::jsonb,
    -- The last day a scheduled digest was claimed (so it is sent once a day).
    last_sent_for date,
    updated_at    timestamptz  not null,
    updated_by    uuid         not null,
    version       bigint       not null default 0,
    constraint ck_owner_digest_hour check (send_hour between 0 and 23),
    constraint ck_owner_digest_sections check (jsonb_typeof(sections) = 'array' and jsonb_array_length(sections) between 1 and 8),
    constraint ck_owner_digest_email check (jsonb_typeof(email_to) = 'array' and jsonb_array_length(email_to) <= 5),
    constraint ck_owner_digest_whatsapp check (jsonb_typeof(whatsapp_to) = 'array' and jsonb_array_length(whatsapp_to) <= 5),
    constraint ck_owner_digest_channel check (not enabled or (via_email and jsonb_array_length(email_to) > 0) or (via_whatsapp and jsonb_array_length(whatsapp_to) > 0))
);
create index ix_owner_digest_due on owner_digest (send_hour) where enabled;
alter table owner_digest enable row level security;
create policy tenant_isolation on owner_digest using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table owner_digest_run (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    day        date         not null,
    trigger    varchar(9)   not null,
    channel    varchar(8)   not null,
    to_masked  varchar(40)  not null,
    status     varchar(7)   not null,
    message    varchar(200),
    at         timestamptz  not null,
    constraint ck_owner_digest_run_trigger check (trigger in ('SCHEDULED', 'MANUAL')),
    constraint ck_owner_digest_run_channel check (channel in ('EMAIL', 'WHATSAPP')),
    constraint ck_owner_digest_run_status check (status in ('SENT', 'FAILED', 'SKIPPED'))
);
create index ix_owner_digest_run_tenant on owner_digest_run (tenant_id, at desc);
alter table owner_digest_run enable row level security;
create policy tenant_isolation on owner_digest_run using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('reporting.digest.view', 'See the owner daily digest settings and its send log'),
    ('reporting.digest.manage', 'Set up, preview and send the owner daily digest');
insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.digest.view'), ('OWNER', 'reporting.digest.manage');
