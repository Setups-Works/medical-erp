-- Data residency and tenant exit (PLT-37): the records the law makes a business keep, and a business's request to leave
-- with a full export and a deletion certificate. retention_rule is reference data shared by every business (no tenant_id).

create table retention_rule (
    code         varchar(30)  primary key,
    label        varchar(120) not null,
    legal_basis  varchar(400) not null,
    years        integer      not null,
    source_url   varchar(300),
    confidence   char(1)      not null,
    sort_order   integer      not null default 0,
    constraint ck_retention_rule_code check (code ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_retention_rule_years check (years between 1 and 30),
    constraint ck_retention_rule_confidence check (confidence in ('A', 'B', 'C'))
);

-- Starting values from the sources recorded in docs/compliance/RESEARCHED_ANSWERS.md; a maintainer changes a row, never code.
insert into retention_rule (code, label, legal_basis, years, source_url, confidence, sort_order) values
    ('GST_RECORDS', 'Tax invoices, purchase bills and GST records', 'CGST Act 2017 s.36: kept for 72 months from the due date of the annual return for the year', 6, 'https://www.indiacode.nic.in/', 'B', 10),
    ('BOOKS_OF_ACCOUNT', 'Books of account and vouchers', 'Companies Act 2013 s.128 (8 financial years); Income-tax Act 1961 s.44AA with Rule 6F (6 years)', 8, 'https://www.mca.gov.in/', 'B', 20),
    ('DRUG_SALE_RECORDS', 'Prescriptions and Schedule H, H1 and X sale records', 'Drugs Rules 1945 r.65: records of Schedule H, H1 and X sales kept for 3 years', 3, 'https://cdsco.gov.in/', 'B', 30);

create table tenant_exit (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    status           varchar(12)  not null,
    reason           varchar(500),
    requested_by     uuid         not null,
    requested_at     timestamptz  not null,
    erase_after      date         not null,
    export_bytes     bytea,
    export_name      varchar(200),
    export_size      bigint,
    export_files     integer,
    export_rows      bigint,
    export_at        timestamptz,
    completed_at     timestamptz,
    completed_by     uuid,
    certificate_no   varchar(40),
    certificate      jsonb,
    cancelled_at     timestamptz,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null default 0,
    constraint ck_tenant_exit_status check (status in ('REQUESTED', 'CANCELLED', 'COMPLETED')),
    constraint ck_tenant_exit_completed check ((status = 'COMPLETED') = (certificate is not null and certificate_no is not null and completed_at is not null)),
    constraint ck_tenant_exit_export check ((export_bytes is null) = (export_name is null))
);
-- Only one exit request can be open for a business at a time.
create unique index uq_tenant_exit_open on tenant_exit (tenant_id) where status = 'REQUESTED';
create unique index uq_tenant_exit_cert on tenant_exit (certificate_no) where certificate_no is not null;
create index ix_tenant_exit_tenant on tenant_exit (tenant_id, requested_at desc);
alter table tenant_exit enable row level security;
create policy tenant_isolation on tenant_exit using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('data.exit.view', 'See where the business''s data lives, what the law makes it keep, and its exit status'),
    ('data.exit.manage', 'Ask to leave MENO: take the full export and have the data erased with a deletion certificate');
insert into role_permission (role, permission_code) values
    ('OWNER', 'data.exit.view'), ('OWNER', 'data.exit.manage'), ('ADMIN', 'data.exit.view');
