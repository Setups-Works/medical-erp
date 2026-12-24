-- CRM-08: paid membership plans and the customers who hold them.
create table membership_plan (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    name             varchar(100)  not null,
    fee              numeric(18,4) not null,
    validity_days    integer       not null,
    discount_percent numeric(5,2)  not null default 0,
    free_delivery    boolean       not null default false,
    is_active        boolean       not null default true,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint ck_membership_plan_name check (name = btrim(name) and length(name) > 0),
    constraint ck_membership_plan_values check (fee >= 0 and validity_days between 1 and 3650
        and discount_percent between 0 and 100),
    constraint uq_membership_plan_tenant unique (id, tenant_id)
);
create unique index ux_membership_plan_name on membership_plan (tenant_id, lower(name));

-- The terms are copied at joining, so a later plan change does not alter a membership already paid for.
create table membership (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    party_id         uuid          not null references party (id),
    plan_id          uuid          not null,
    plan_name        varchar(100)  not null,
    fee              numeric(18,4) not null,
    discount_percent numeric(5,2)  not null,
    free_delivery    boolean       not null,
    starts_on        date          not null,
    ends_on          date          not null,
    status           varchar(9)    not null default 'ACTIVE',
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_membership_plan foreign key (plan_id, tenant_id) references membership_plan (id, tenant_id),
    constraint ck_membership_dates check (ends_on >= starts_on),
    constraint ck_membership_status check (status in ('ACTIVE', 'CANCELLED'))
);
create index ix_membership_tenant on membership (tenant_id, ends_on);
create index ix_membership_party on membership (tenant_id, party_id);
alter table membership_plan enable row level security;
create policy tenant_isolation on membership_plan using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table membership enable row level security;
create policy tenant_isolation on membership using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('crm.membership.view', 'See membership plans and members');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.membership.view'), ('BRANCH_MANAGER', 'crm.membership.view'), ('BILLING_OPERATOR', 'crm.membership.view');
insert into permission (code, description) values ('crm.membership.manage', 'Change membership plans and members');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.membership.manage'), ('BRANCH_MANAGER', 'crm.membership.manage');

insert into alert_rule_type (code, sort_order, label, description, threshold_unit, min_value, max_value, default_threshold)
    select 'MEMBERSHIP_RENEWAL', coalesce(max(sort_order), 0) + 1, 'Membership renewal',
           'A customer membership is about to end.', 'DAYS', 1, 90, 15 from alert_rule_type;
