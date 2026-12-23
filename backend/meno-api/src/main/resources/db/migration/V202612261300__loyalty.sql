-- PTY-08: the reward rules of a business. Off until the business turns it on.
create table loyalty_program (
    tenant_id          uuid          primary key references tenant (id),
    enabled            boolean       not null default false,
    points_per_hundred numeric(7,2)  not null default 0,
    point_value        numeric(10,2) not null default 0,
    min_redeem_points  integer       not null default 0,
    created_at         timestamptz   not null,
    created_by         uuid,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    version            bigint        not null default 0,
    constraint ck_loyalty_program_values check (points_per_hundred between 0 and 10000
        and point_value between 0 and 10000 and min_redeem_points between 0 and 1000000)
);
alter table loyalty_program enable row level security;
create policy tenant_isolation on loyalty_program using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('crm.loyalty.view', 'See loyalty rules and points');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.loyalty.view'), ('BRANCH_MANAGER', 'crm.loyalty.view'), ('BILLING_OPERATOR', 'crm.loyalty.view');
insert into permission (code, description) values ('crm.loyalty.manage', 'Change loyalty rules and adjust points');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.loyalty.manage'), ('BRANCH_MANAGER', 'crm.loyalty.manage');
