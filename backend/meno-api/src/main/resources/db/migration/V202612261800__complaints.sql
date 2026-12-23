-- CRM-02: complaints from customers and retailers.
create table complaint_type (
    code       varchar(20) primary key,
    label      varchar(60) not null,
    sort_order integer     not null
);
insert into complaint_type (code, label, sort_order) values
    ('WRONG_ITEM', 'Wrong item', 1), ('SHORT_SUPPLY', 'Short supply', 2), ('DAMAGED', 'Damaged', 3),
    ('BILLING', 'Billing error', 4), ('OTHER', 'Other', 5);

create table complaint (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    doc_no         integer       not null,
    type_code      varchar(20)   not null references complaint_type (code),
    party_id       uuid          references party (id),
    complainant    varchar(200)  not null,
    bill_no        varchar(40),
    invoice_id     uuid,
    details        varchar(1000) not null,
    status         varchar(11)   not null default 'OPEN',
    owner_name     varchar(100),
    due_date       date,
    resolution     varchar(1000),
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint uq_complaint_no unique (tenant_id, doc_no),
    constraint ck_complaint_text check (length(btrim(complainant)) > 0 and length(btrim(details)) > 0),
    constraint ck_complaint_status check (status in ('OPEN', 'IN_PROGRESS', 'RESOLVED')),
    constraint ck_complaint_resolution check (status <> 'RESOLVED' or length(btrim(coalesce(resolution, ''))) > 0)
);
create index ix_complaint_tenant on complaint (tenant_id, status, due_date);
alter table complaint enable row level security;
create policy tenant_isolation on complaint using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('crm.complaint.view', 'See complaints');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.complaint.view'), ('BRANCH_MANAGER', 'crm.complaint.view'), ('BILLING_OPERATOR', 'crm.complaint.view'), ('PHARMACIST', 'crm.complaint.view');
insert into permission (code, description) values ('crm.complaint.manage', 'Log and resolve complaints');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.complaint.manage'), ('BRANCH_MANAGER', 'crm.complaint.manage'), ('BILLING_OPERATOR', 'crm.complaint.manage'), ('PHARMACIST', 'crm.complaint.manage');
