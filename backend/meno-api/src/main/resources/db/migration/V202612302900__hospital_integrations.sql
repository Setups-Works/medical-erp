-- INT-01, INT-07, INT-08, INT-09, INT-13, INT-14 (/admin/integrations).
-- A hospital pharmacy bills ward issues as ordinary sales bills, so stock, tax and numbering stay in one place; the tables here
-- hold the admission, what the ward asked for, which bills belong to it, the insurer's share and the claim.

-- INT-01: the business's own GSP / IRP account (the key is sealed).
create table gsp_connection (
    tenant_id        uuid          primary key references tenant (id),
    einvoice_url     varchar(500)  not null,
    eway_url         varchar(500),
    auth_header      varchar(60)   not null,
    secret_cipher    bytea         not null,
    secret_nonce     bytea         not null,
    wrapped_data_key bytea         not null,
    wrapping_key_id  varchar(100)  not null,
    last_ok_at       timestamptz,
    last_error       varchar(300),
    last_error_at    timestamptz,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint ck_gsp_urls check (einvoice_url ~ '^https?://[^[:space:]]+$' and (eway_url is null or eway_url ~ '^https?://[^[:space:]]+$')),
    constraint ck_gsp_header check (auth_header ~ '^[A-Za-z][A-Za-z0-9-]*$')
);
alter table gsp_connection enable row level security;
create policy tenant_isolation on gsp_connection using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into lookup_option (list_code, code, label, sort_order) values ('einvoice_provider', 'GSP', 'GSP / IRP account of the business', 20);

insert into lookup_option (list_code, code, label, sort_order) values
    ('hospital_payer_type', 'INSURER', 'Insurance company', 1),
    ('hospital_payer_type', 'TPA', 'Third party administrator (TPA)', 2),
    ('hospital_payer_type', 'CORPORATE', 'Company paying for its staff', 3);

create table hospital_payer (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    name            varchar(120)  not null,
    payer_type      varchar(30)   not null,
    type_list       varchar(50)   not null default 'hospital_payer_type',
    copay_pct       numeric(5,2)  not null default 0,
    active          boolean       not null default true,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_hospital_payer_type foreign key (type_list, payer_type) references lookup_option (list_code, code),
    constraint ck_hospital_payer_name check (length(btrim(name)) between 1 and 120 and name !~ '[[:cntrl:]]'),
    constraint ck_hospital_payer_copay check (copay_pct between 0 and 100),
    constraint uq_hospital_payer_tenant unique (id, tenant_id)
);
create unique index ux_hospital_payer_name on hospital_payer (tenant_id, lower(name));
alter table hospital_payer enable row level security;
create policy tenant_isolation on hospital_payer using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table hospital_admission (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    ip_no            varchar(40)   not null,
    patient_cipher   bytea         not null,
    patient_nonce    bytea         not null,
    wrapped_data_key bytea         not null,
    wrapping_key_id  varchar(100)  not null,
    ward             varchar(60)   not null,
    bed              varchar(20),
    doctor_name      varchar(120),
    payer_id         uuid,
    payer_ref        varchar(60),
    copay_pct        numeric(5,2)  not null default 0,
    status           varchar(12)   not null default 'ADMITTED',
    source           varchar(6)    not null default 'MANUAL',
    admitted_on      date          not null,
    discharged_on    date,
    final_statement  jsonb,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_hospital_admission_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_hospital_admission_payer foreign key (payer_id, tenant_id) references hospital_payer (id, tenant_id),
    constraint ck_hospital_admission_ip check (ip_no ~ '^[A-Za-z0-9][A-Za-z0-9/._-]*$'),
    constraint ck_hospital_admission_ward check (length(btrim(ward)) between 1 and 60 and ward !~ '[[:cntrl:]]'),
    constraint ck_hospital_admission_copay check (copay_pct between 0 and 100),
    constraint ck_hospital_admission_status check (status in ('ADMITTED', 'DISCHARGED', 'CANCELLED')),
    constraint ck_hospital_admission_source check (source in ('MANUAL', 'HMIS')),
    constraint ck_hospital_admission_dates check (discharged_on is null or discharged_on >= admitted_on),
    constraint ck_hospital_admission_final check ((status = 'DISCHARGED') = (final_statement is not null and discharged_on is not null)),
    constraint uq_hospital_admission_ip unique (tenant_id, ip_no),
    constraint uq_hospital_admission_tenant unique (id, tenant_id)
);
create index ix_hospital_admission_list on hospital_admission (tenant_id, branch_id, status, admitted_on desc);
alter table hospital_admission enable row level security;
create policy tenant_isolation on hospital_admission using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table hospital_indent (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    admission_id    uuid          not null,
    ref_no          varchar(40)   not null,
    status          varchar(10)   not null default 'OPEN',
    source          varchar(6)    not null default 'MANUAL',
    note            varchar(300),
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_hospital_indent_admission foreign key (admission_id, tenant_id) references hospital_admission (id, tenant_id),
    constraint ck_hospital_indent_status check (status in ('OPEN', 'PARTIAL', 'ISSUED', 'CANCELLED')),
    constraint ck_hospital_indent_source check (source in ('MANUAL', 'HMIS')),
    constraint uq_hospital_indent_ref unique (tenant_id, ref_no),
    constraint uq_hospital_indent_tenant unique (id, tenant_id)
);
create index ix_hospital_indent_admission on hospital_indent (tenant_id, admission_id);
alter table hospital_indent enable row level security;
create policy tenant_isolation on hospital_indent using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table hospital_indent_line (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    indent_id       uuid          not null,
    line_no         integer       not null,
    item_id         uuid,
    item_name       varchar(200)  not null,
    qty             numeric(14,3) not null,
    constraint fk_hospital_indent_line foreign key (indent_id, tenant_id) references hospital_indent (id, tenant_id) on delete cascade,
    constraint ck_hospital_indent_line_qty check (qty > 0),
    constraint ck_hospital_indent_line_name check (length(btrim(item_name)) between 1 and 200 and item_name !~ '[[:cntrl:]]'),
    constraint uq_hospital_indent_line unique (indent_id, line_no)
);
create index ix_hospital_indent_line on hospital_indent_line (tenant_id, indent_id);
alter table hospital_indent_line enable row level security;
create policy tenant_isolation on hospital_indent_line using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- A bill belongs to at most one admission.
create table hospital_admission_bill (
    tenant_id       uuid          not null references tenant (id),
    invoice_id      uuid          not null,
    admission_id    uuid          not null,
    indent_id       uuid,
    linked_at       timestamptz   not null,
    linked_by       uuid,
    primary key (tenant_id, invoice_id),
    constraint fk_hospital_bill_admission foreign key (admission_id, tenant_id) references hospital_admission (id, tenant_id),
    constraint fk_hospital_bill_indent foreign key (indent_id, tenant_id) references hospital_indent (id, tenant_id)
);
create index ix_hospital_bill_admission on hospital_admission_bill (tenant_id, admission_id);
alter table hospital_admission_bill enable row level security;
create policy tenant_isolation on hospital_admission_bill using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table hospital_claim (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    admission_id    uuid          not null,
    claim_ref       varchar(60),
    status          varchar(10)   not null default 'DRAFT',
    claimed         numeric(18,4) not null,
    approved        numeric(18,4),
    settled         numeric(18,4),
    note            varchar(300),
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_hospital_claim_admission foreign key (admission_id, tenant_id) references hospital_admission (id, tenant_id),
    constraint ck_hospital_claim_status check (status in ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED', 'SETTLED')),
    constraint ck_hospital_claim_amounts check (claimed > 0 and (approved is null or (approved >= 0 and approved <= claimed))
        and (settled is null or (settled >= 0 and approved is not null and settled <= approved))),
    constraint uq_hospital_claim_admission unique (tenant_id, admission_id)
);
alter table hospital_claim enable row level security;
create policy tenant_isolation on hospital_claim using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- INT-08 / INT-07: a prescription sent by a clinic's software or the business's ABDM integrator; patient and lines sealed.
create table inbound_prescription (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    source           varchar(6)    not null,
    external_ref     varchar(80)   not null,
    payload_cipher   bytea         not null,
    payload_nonce    bytea         not null,
    wrapped_data_key bytea         not null,
    wrapping_key_id  varchar(100)  not null,
    line_count       integer       not null,
    status           varchar(10)   not null default 'NEW',
    invoice_id       uuid,
    invoice_no       varchar(40),
    reject_reason    varchar(200),
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint ck_inbound_rx_source check (source in ('EMR', 'HMIS', 'ABDM')),
    constraint ck_inbound_rx_status check (status in ('NEW', 'DISPENSED', 'REJECTED')),
    constraint ck_inbound_rx_done check ((status = 'DISPENSED') = (invoice_id is not null) and (status = 'REJECTED') = (reject_reason is not null)),
    constraint ck_inbound_rx_lines check (line_count > 0),
    constraint uq_inbound_rx_ref unique (tenant_id, source, external_ref)
);
create index ix_inbound_rx_list on inbound_prescription (tenant_id, status, created_at desc);
alter table inbound_prescription enable row level security;
create policy tenant_isolation on inbound_prescription using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('hospital.ip.view', 'See admissions, ward indents and IP bills'),
    ('hospital.ip.manage', 'Admit patients, raise indents, link bills and discharge'),
    ('hospital.claim.manage', 'Keep insurer and corporate payers and their claims'),
    ('hospital.rx.view', 'See prescriptions sent by clinic software'),
    ('hospital.rx.manage', 'Mark received prescriptions dispensed or rejected'),
    ('sales.gsp.manage', 'Connect the business''s GST provider account');
insert into role_permission (role, permission_code)
    select r, p from unnest(array['OWNER', 'BRANCH_MANAGER', 'PHARMACIST']) r,
        unnest(array['hospital.ip.view', 'hospital.ip.manage', 'hospital.rx.view', 'hospital.rx.manage']) p;
insert into role_permission (role, permission_code) values
    ('OWNER', 'hospital.claim.manage'), ('ACCOUNTANT', 'hospital.claim.manage'), ('ACCOUNTANT', 'hospital.ip.view'), ('OWNER', 'sales.gsp.manage');

-- Programs connect with an API key of these scopes (ADM-12).
insert into api_scope (code, sort_order, label, description, permissions, writes, personal_data) values
    ('eprescriptions.write', 210, 'Send prescriptions', 'Clinic software or an ABDM integrator sends prescriptions to be dispensed.', array['hospital.rx.manage'], true, true),
    ('hospital.write', 220, 'Send admissions and ward indents', 'A hospital system admits patients and raises ward indents.', array['hospital.ip.view', 'hospital.ip.manage'], true, true),
    ('ipbills.read', 230, 'Read IP bills', 'The consolidated pharmacy bill of an admission.', array['hospital.ip.view'], false, true);
insert into api_scope_endpoint (scope_code, sort_order, method, path, summary) values
    ('eprescriptions.write', 10, 'POST', '/api/v1/eprescriptions', 'Send a prescription'),
    ('eprescriptions.write', 20, 'POST', '/api/v1/eprescriptions/fhir', 'Send a FHIR bundle (ABDM integrators)'),
    ('hospital.write', 10, 'POST', '/api/v1/hospital/admissions', 'Admit a patient'),
    ('hospital.write', 20, 'GET', '/api/v1/hospital/admissions', 'Find admissions, for example by IP number'),
    ('hospital.write', 30, 'POST', '/api/v1/hospital/admissions/*/indents', 'Raise a ward indent'),
    ('ipbills.read', 10, 'GET', '/api/v1/hospital/admissions', 'Find admissions by IP number'),
    ('ipbills.read', 20, 'GET', '/api/v1/hospital/admissions/*/statement', 'The consolidated bill of an admission');
