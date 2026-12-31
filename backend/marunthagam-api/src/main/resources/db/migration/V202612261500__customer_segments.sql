-- CRM-10: customer groups worked out from rules. Members are computed when read, never stored.
create table customer_segment (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    name          varchar(100)  not null,
    within_days   integer       not null,
    min_bills     integer,
    min_spend     numeric(18,4),
    inactive_days integer,
    schedule_code varchar(50),
    is_active     boolean       not null default true,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint ck_customer_segment_name check (name = btrim(name) and length(name) > 0),
    constraint ck_customer_segment_within check (within_days between 1 and 3650),
    constraint ck_customer_segment_values check ((min_bills is null or min_bills between 1 and 10000)
        and (min_spend is null or min_spend > 0) and (inactive_days is null or inactive_days between 1 and 3650)),
    constraint ck_customer_segment_rule
        check (min_bills is not null or min_spend is not null or inactive_days is not null or schedule_code is not null)
);
create unique index ux_customer_segment_name on customer_segment (tenant_id, lower(name));
alter table customer_segment enable row level security;
create policy tenant_isolation on customer_segment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('crm.segment.view', 'See customer segments');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.segment.view'), ('BRANCH_MANAGER', 'crm.segment.view');
insert into permission (code, description) values ('crm.segment.manage', 'Create and change customer segments');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.segment.manage'), ('BRANCH_MANAGER', 'crm.segment.manage');
