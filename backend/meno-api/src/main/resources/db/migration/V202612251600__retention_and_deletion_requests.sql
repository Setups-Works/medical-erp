-- ADM-09 / CMP-07: how long each kind of record is kept (never below the legal minimum in retention_rule), a legal hold,
-- and the patients' deletion requests (DPDP Act 2023; docs/compliance/RESEARCHED_ANSWERS.md R-09, R-23).
create table tenant_retention_policy (
    tenant_id  uuid        not null references tenant (id),
    rule_code  varchar(30) not null references retention_rule (code),
    keep_years integer     not null,
    legal_hold boolean     not null default false,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null default 0,
    primary key (tenant_id, rule_code),
    constraint ck_tenant_retention_years check (keep_years between 1 and 30)
);

create table data_deletion_request (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    customer_id   uuid         not null references party (id),
    requested_on  date         not null,
    note          varchar(500),
    status        varchar(8)   not null default 'OPEN',
    decision_note varchar(500),
    decided_at    timestamptz,
    decided_by    uuid,
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint ck_data_deletion_status check (status in ('OPEN', 'DONE', 'REFUSED')),
    constraint ck_data_deletion_decided check ((status = 'OPEN') = (decided_at is null)),
    constraint ck_data_deletion_refusal check (status <> 'REFUSED' or decision_note is not null)
);
create unique index uq_data_deletion_open on data_deletion_request (tenant_id, customer_id) where status = 'OPEN';
create index ix_data_deletion_tenant on data_deletion_request (tenant_id, requested_on desc);

alter table tenant_retention_policy enable row level security;
create policy tenant_isolation on tenant_retention_policy
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table data_deletion_request enable row level security;
create policy tenant_isolation on data_deletion_request
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('compliance.retention.view', 'See data retention periods and deletion requests'),
    ('compliance.retention.manage', 'Change retention periods and decide deletion requests');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.retention.view'),
    ('OWNER', 'compliance.retention.manage'),
    ('AUDITOR', 'compliance.retention.view');
