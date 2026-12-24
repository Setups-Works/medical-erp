-- GST-12 reverse charge, GST-14 IMS actions, CMP-02 duplicate Schedule X prescription copies.
create table gst_rcm_supply (
    id             uuid          not null,
    tenant_id      uuid          not null references tenant (id),
    branch_id      uuid          not null,
    company_id     uuid          not null,
    fy             varchar(7)    not null,
    seq            integer       not null,
    doc_no         varchar(30)   not null,
    doc_date       date          not null,
    supplier_name  varchar(200)  not null,
    supplier_gstin varchar(15),
    description    varchar(200)  not null,
    hsn_sac        varchar(8)    not null,
    inter_state    boolean       not null,
    taxable        numeric(18,4) not null,
    gst_rate       numeric(6,3)  not null,
    cgst           numeric(18,4) not null,
    sgst           numeric(18,4) not null,
    igst           numeric(18,4) not null,
    status         varchar(10)   not null default 'POSTED',
    cancel_reason  varchar(200),
    cancelled_at   timestamptz,
    created_at     timestamptz   not null default now(),
    created_by     uuid,
    primary key (tenant_id, id),
    constraint uq_gst_rcm_no unique (tenant_id, company_id, fy, seq),
    constraint ck_gst_rcm_status check (status in ('POSTED', 'CANCELLED')),
    constraint ck_gst_rcm_amounts check (taxable > 0 and gst_rate > 0 and gst_rate <= 100)
);
create index ix_gst_rcm_date on gst_rcm_supply (tenant_id, company_id, doc_date);
create table gst_ims_action (
    tenant_id      uuid         not null references tenant (id),
    company_id     uuid         not null,
    period         char(7)      not null,
    supplier_gstin varchar(15)  not null,
    invoice_key    varchar(60)  not null,
    action         varchar(10)  not null,
    remarks        varchar(200),
    updated_at     timestamptz  not null default now(),
    updated_by     uuid,
    primary key (tenant_id, company_id, period, supplier_gstin, invoice_key),
    constraint ck_gst_ims_action check (action in ('ACCEPTED', 'REJECTED', 'PENDING')),
    constraint ck_gst_ims_remarks check (action <> 'REJECTED' or remarks is not null)
);
create table schedule_x_copy (
    tenant_id       uuid         not null references tenant (id),
    prescription_id uuid         not null,
    file_reference  varchar(80)  not null,
    retain_until    date         not null,
    created_at      timestamptz  not null default now(),
    created_by      uuid,
    primary key (tenant_id, prescription_id)
);
alter table gst_rcm_supply enable row level security;
create policy tenant_isolation on gst_rcm_supply using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table gst_ims_action enable row level security;
create policy tenant_isolation on gst_ims_action using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table schedule_x_copy enable row level security;
create policy tenant_isolation on schedule_x_copy using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('compliance.register.manage', 'Record retained Schedule X prescription copies');
insert into role_permission (role, permission_code) values ('OWNER', 'compliance.register.manage'), ('PHARMACIST', 'compliance.register.manage');
