-- CRM-12: the dates worth greeting a customer on, and the festivals the business chooses.
create table customer_occasion (
    tenant_id        uuid        not null references tenant (id),
    party_id         uuid        not null references party (id),
    birth_date       date,
    anniversary_date date,
    updated_at       timestamptz not null,
    updated_by       uuid,
    primary key (tenant_id, party_id),
    constraint ck_customer_occasion_any check (birth_date is not null or anniversary_date is not null)
);
create table festival (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    name       varchar(100) not null,
    on_date    date         not null,
    template   varchar(80)  not null,
    created_at timestamptz  not null,
    created_by uuid,
    constraint ck_festival_name check (length(btrim(name)) > 0)
);
create unique index ux_festival on festival (tenant_id, on_date, lower(name));
alter table customer_occasion enable row level security;
create policy tenant_isolation on customer_occasion using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table festival enable row level security;
create policy tenant_isolation on festival using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('crm.greeting.manage', 'Set up and send greetings');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.greeting.manage'), ('BRANCH_MANAGER', 'crm.greeting.manage');
