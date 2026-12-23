-- Multi-language screens (PLT-18, /admin/company): Tamil and Hindi beside English, and each person's own choice.
insert into lookup_option (list_code, code, label, sort_order) values
    ('language', 'TA', 'தமிழ் (Tamil)', 2),
    ('language', 'HI', 'हिन्दी (Hindi)', 3),
    -- The languages the support team calls back in. It shared the list above, which would now promise calls in Tamil and Hindi.
    ('support_language', 'EN', 'English', 1);

-- No row: the person follows the business's language (tenant.language).
create table user_language (
    tenant_id   uuid        not null references tenant (id),
    user_id     uuid        not null references app_user (id) on delete cascade,
    language    varchar(50) not null,
    updated_at  timestamptz not null,
    primary key (tenant_id, user_id),
    constraint ck_user_language_code check (language ~ '^[A-Z0-9_]+$')
);
alter table user_language enable row level security;
create policy tenant_isolation on user_language using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
