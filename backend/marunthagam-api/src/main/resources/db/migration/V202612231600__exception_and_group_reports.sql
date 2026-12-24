-- reporting: the Exception report (RPT-18) and Group register (RPT-22), plus the record of counter bills refused for
-- want of stock (the exception report's "negative-stock attempts"), which nothing kept until now.
create table sales_refused_bill (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    branch_id   uuid,
    refused_by  uuid,
    refused_at  timestamptz  not null,
    reason_code varchar(60)  not null,
    message     varchar(300) not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint fk_sales_refused_bill_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint ck_sales_refused_bill_reason check (reason_code ~ '^[A-Z][A-Z0-9_]{1,59}$')
);
create index ix_sales_refused_bill_at on sales_refused_bill (tenant_id, refused_at);
alter table sales_refused_bill enable row level security;
create policy tenant_isolation on sales_refused_bill using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('reporting.exceptions.view', 'See the exception (bill audit) report'),
    ('reporting.exceptions.export', 'Download the exception report as a file'),
    ('reporting.groups.view', 'See the group register'),
    ('reporting.groups.export', 'Download the group register as a file');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.exceptions.view'), ('BRANCH_MANAGER', 'reporting.exceptions.view'), ('AUDITOR', 'reporting.exceptions.view'),
    ('OWNER', 'reporting.exceptions.export'), ('BRANCH_MANAGER', 'reporting.exceptions.export'), ('AUDITOR', 'reporting.exceptions.export'),
    ('OWNER', 'reporting.groups.view'), ('BRANCH_MANAGER', 'reporting.groups.view'),
    ('OWNER', 'reporting.groups.export'), ('BRANCH_MANAGER', 'reporting.groups.export');
