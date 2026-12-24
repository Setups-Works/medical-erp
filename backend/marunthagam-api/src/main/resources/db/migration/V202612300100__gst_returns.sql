-- ACX-09, GST-03, GST-04, GST-05, GST-10: return preparation. MENO never files: filing status is what the user records.
create table gst_filing_status (
    tenant_id   uuid        not null references tenant (id),
    company_id  uuid        not null,
    period      char(7)     not null,
    return_type varchar(6)  not null,
    filed_on    date        not null,
    arn         varchar(20),
    created_at  timestamptz not null default now(),
    created_by  uuid,
    primary key (tenant_id, company_id, period, return_type),
    constraint ck_gst_filing_type check (return_type in ('GSTR1', 'GSTR3B')),
    constraint ck_gst_filing_period check (period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$')
);
create table gst_itc_block (
    tenant_id           uuid         not null references tenant (id),
    purchase_invoice_id uuid         not null,
    reason              varchar(200) not null,
    created_at          timestamptz  not null default now(),
    created_by          uuid,
    primary key (tenant_id, purchase_invoice_id),
    constraint ck_gst_itc_reason check (length(btrim(reason)) > 0)
);
create table gst_2b_invoice (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    company_id     uuid          not null,
    period         char(7)       not null,
    supplier_gstin varchar(15)   not null,
    supplier_name  varchar(200),
    invoice_no     varchar(40)   not null,
    invoice_date   date,
    taxable        numeric(18,4) not null,
    tax            numeric(18,4) not null,
    created_at     timestamptz   not null default now(),
    created_by     uuid
);
create index ix_gst_2b_period on gst_2b_invoice (tenant_id, company_id, period);
alter table gst_filing_status enable row level security;
create policy tenant_isolation on gst_filing_status using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table gst_itc_block enable row level security;
create policy tenant_isolation on gst_itc_block using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table gst_2b_invoice enable row level security;
create policy tenant_isolation on gst_2b_invoice using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('taxation.return.manage', 'Record GST filings, block credit and import GSTR-2B');
insert into role_permission (role, permission_code) values ('OWNER', 'taxation.return.manage'), ('ACCOUNTANT', 'taxation.return.manage');
insert into role_permission (role, permission_code) values ('AUDITOR', 'taxation.report.view') on conflict do nothing;
