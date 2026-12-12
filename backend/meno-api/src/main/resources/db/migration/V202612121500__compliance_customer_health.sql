-- PTY-02: a retail customer's gender, birth year and allergy note. Health data (SECURITY.md: restricted): the three are
-- stored only as one application-encrypted value, and every read records who and why. Birth year, not date of birth:
-- the least that gives an age. ⚠ Consent wording and retention are not confirmed (COMPLIANCE.md "Patient data").
-- ⚠ Who may read and change it (OWNER, PHARMACIST) is this task's own choice; Prakalya (BA) to confirm.

insert into permission (code, description) values
    ('compliance.patient.read', 'Read a customer''s health notes for a recorded purpose'),
    ('compliance.patient.manage', 'Change a customer''s health notes');

insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.patient.read'), ('PHARMACIST', 'compliance.patient.read'),
    ('OWNER', 'compliance.patient.manage'), ('PHARMACIST', 'compliance.patient.manage');

insert into lookup_option (list_code, code, label, sort_order) values
    ('gender', 'FEMALE', 'Female', 1),
    ('gender', 'MALE', 'Male', 2),
    ('gender', 'OTHER', 'Other', 3);

create table customer_health (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenant (id),
    party_id            uuid         not null references party (id),
    payload_ciphertext  bytea        not null,
    payload_nonce       bytea        not null,
    wrapped_data_key    bytea        not null,
    wrapping_key_id     varchar(100) not null,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null default 0,
    constraint uq_customer_health_party unique (tenant_id, party_id),
    constraint ck_customer_health_ciphertext check (octet_length(payload_ciphertext) > 0 and octet_length(payload_nonce) = 12
        and octet_length(wrapped_data_key) > 0)
);

create table customer_health_access (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    party_id    uuid         not null references party (id),
    actor_id    uuid         not null,
    purpose     varchar(40)  not null,
    accessed_at timestamptz  not null,
    constraint ck_customer_health_access_purpose check (purpose in
        ('DISPENSING', 'CUSTOMER_REQUEST', 'LEGAL_INSPECTION', 'PHARMACY_AUDIT', 'OTHER'))
);
create index ix_customer_health_access_tenant_party on customer_health_access (tenant_id, party_id, accessed_at desc);

alter table customer_health enable row level security;
create policy tenant_isolation on customer_health using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table customer_health_access enable row level security;
create policy tenant_isolation on customer_health_access using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
