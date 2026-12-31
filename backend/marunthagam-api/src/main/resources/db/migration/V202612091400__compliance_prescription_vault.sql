-- Prescriptions are restricted health data. The payload and attachments are application-encrypted before storage;
-- RLS remains the tenant boundary. Retention values are copied from the tenant's schedule_rule and are not legal
-- defaults. No purge job is installed while the start trigger and exceptions remain under review (R-09 / SEC-17).
insert into permission (code, description) values
    ('compliance.prescription.view', 'View prescription record lists'),
    ('compliance.prescription.manage', 'Capture and manage prescription records'),
    ('compliance.prescription.attach', 'Add encrypted prescription attachments'),
    ('compliance.prescription.read', 'Read restricted prescription details for a recorded purpose'),
    ('compliance.prescription.legalhold', 'Manage the tenant prescription legal hold');

insert into permission_module (code, label, sort_order) values ('compliance', 'Prescription compliance', 12)
    on conflict (code) do nothing;

-- PAGES.md assigns the read-only Auditor role to prescription list and details.
insert into role (code, label, invitable, sort_order) values ('AUDITOR', 'Auditor', true, 9);

insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.prescription.view'), ('BRANCH_MANAGER', 'compliance.prescription.view'),
    ('PHARMACIST', 'compliance.prescription.view'), ('AUDITOR', 'compliance.prescription.view'),
    ('OWNER', 'compliance.prescription.manage'), ('BRANCH_MANAGER', 'compliance.prescription.manage'),
    ('PHARMACIST', 'compliance.prescription.manage'),
    ('OWNER', 'compliance.prescription.attach'), ('PHARMACIST', 'compliance.prescription.attach'),
    ('OWNER', 'compliance.prescription.read'), ('BRANCH_MANAGER', 'compliance.prescription.read'),
    ('PHARMACIST', 'compliance.prescription.read'), ('AUDITOR', 'compliance.prescription.read'),
    ('OWNER', 'compliance.prescription.legalhold');

create table tenant_prescription_vault_policy (
    tenant_id       uuid        primary key references tenant (id),
    legal_hold      boolean     not null default false,
    created_at      timestamptz not null,
    created_by      uuid,
    updated_at      timestamptz not null,
    updated_by      uuid,
    version         bigint      not null default 1
);

create table prescription (
    id                      uuid        primary key,
    tenant_id               uuid        not null references tenant (id),
    branch_id               uuid        not null,
    -- Invoice integration is a UUID reference until the sales module publishes its facade/table (P4).
    invoice_id              uuid,
    invoice_number_snapshot varchar(40),
    schedule_code           varchar(50) not null,
    schedule_list           varchar(50) not null default 'drug_schedule',
    rx_number               varchar(80),
    rx_date                 date,
    patient_ciphertext      bytea       not null,
    patient_nonce           bytea       not null,
    patient_name_length     smallint    not null,
    wrapped_data_key        bytea       not null,
    wrapping_key_id         varchar(100) not null,
    retention_years         smallint,
    retention_source        varchar(300),
    retention_start_date    date,
    created_at              timestamptz not null,
    created_by              uuid,
    updated_at              timestamptz not null,
    updated_by              uuid,
    version                 bigint      not null default 1,
    constraint uq_prescription_tenant_id unique (id, tenant_id),
    constraint fk_prescription_branch_tenant foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_prescription_schedule foreign key (schedule_list, schedule_code) references lookup_option (list_code, code),
    constraint ck_prescription_rx_number check (rx_number is null or length(btrim(rx_number)) between 1 and 80),
    constraint ck_prescription_invoice_number check (invoice_number_snapshot is null or length(btrim(invoice_number_snapshot)) between 1 and 40),
    constraint ck_prescription_invoice_pair check ((invoice_id is null) = (invoice_number_snapshot is null)),
    constraint ck_prescription_retention check (retention_years is null or retention_years between 0 and 100),
    constraint ck_prescription_retention_source check (retention_source is null or length(btrim(retention_source)) between 1 and 300),
    constraint ck_prescription_patient_name_length check (patient_name_length between 1 and 120),
    constraint ck_prescription_ciphertext check (octet_length(patient_ciphertext) > 0 and octet_length(patient_nonce) = 12 and octet_length(wrapped_data_key) > 0)
);
create index ix_prescription_tenant_branch_date on prescription (tenant_id, branch_id, rx_date desc, id);
create index ix_prescription_tenant_invoice on prescription (tenant_id, invoice_id) where invoice_id is not null;

create table prescription_attachment (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenant (id),
    prescription_id     uuid         not null,
    original_name       varchar(255) not null,
    content_type        varchar(100) not null,
    size_bytes          bigint       not null,
    sha256              char(64)     not null,
    content_ciphertext  bytea        not null,
    content_nonce       bytea        not null,
    wrapped_data_key    bytea        not null,
    wrapping_key_id     varchar(100) not null,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null default 1,
    constraint fk_prescription_attachment_tenant foreign key (prescription_id, tenant_id)
        references prescription (id, tenant_id),
    constraint ck_prescription_attachment_name check (length(btrim(original_name)) between 1 and 255),
    constraint ck_prescription_attachment_type check (content_type in ('application/pdf', 'image/jpeg', 'image/png')),
    constraint ck_prescription_attachment_size check (size_bytes > 0),
    constraint ck_prescription_attachment_sha256 check (sha256 ~ '^[0-9a-f]{64}$'),
    constraint ck_prescription_attachment_ciphertext check (octet_length(content_ciphertext) > 0 and octet_length(content_nonce) = 12 and octet_length(wrapped_data_key) > 0)
);
create index ix_prescription_attachment_tenant_parent on prescription_attachment (tenant_id, prescription_id, created_at);

create table prescription_access_event (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    prescription_id uuid         not null,
    actor_id        uuid         not null,
    purpose         varchar(40)  not null,
    accessed_at     timestamptz  not null,
    constraint fk_prescription_access_tenant foreign key (prescription_id, tenant_id)
        references prescription (id, tenant_id),
    constraint ck_prescription_access_purpose check (purpose in ('DISPENSING', 'CUSTOMER_REQUEST', 'LEGAL_INSPECTION', 'PHARMACY_AUDIT', 'OTHER'))
);
create index ix_prescription_access_tenant_parent on prescription_access_event (tenant_id, prescription_id, accessed_at desc);

alter table tenant_prescription_vault_policy enable row level security;
create policy tenant_isolation on tenant_prescription_vault_policy using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table prescription enable row level security;
create policy tenant_isolation on prescription using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table prescription_attachment enable row level security;
create policy tenant_isolation on prescription_attachment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table prescription_access_event enable row level security;
create policy tenant_isolation on prescription_access_event using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Retention cleanup is intentionally not scheduled until R-09 confirms the start trigger and exceptions.
