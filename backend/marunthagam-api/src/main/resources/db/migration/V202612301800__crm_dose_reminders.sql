-- NTF-06: dose-time reminders to patients, opt-in only. What medicine a person takes and when is health data, so the medicine
-- name is sealed (envelope encryption) and consent is recorded per plan and can be withdrawn.
create table crm_dose_setting (
    tenant_id     uuid        primary key references tenant (id),
    enabled       boolean     not null default false,
    template      varchar(80),
    name_medicine boolean     not null default false,
    updated_at    timestamptz not null,
    updated_by    uuid,
    constraint ck_crm_dose_enabled check (not enabled or template is not null)
);

create table crm_dose_plan (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenant (id),
    party_id            uuid         not null references party (id),
    medicine_ciphertext bytea,
    medicine_nonce      bytea,
    medicine_wrapped_key bytea,
    medicine_key_id     varchar(100),
    times               varchar(5)[] not null,
    start_date          date         not null,
    end_date            date         not null,
    consent_given_by    varchar(8)   not null,
    consent_at          timestamptz  not null,
    consent_by          uuid,
    withdrawn_at        timestamptz,
    withdrawn_by        uuid,
    active              boolean      not null default true,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null default 0,
    constraint ck_crm_dose_times check (cardinality(times) between 1 and 6),
    constraint ck_crm_dose_dates check (end_date >= start_date and end_date - start_date <= 366),
    constraint ck_crm_dose_given check (consent_given_by in ('PATIENT', 'GUARDIAN')),
    constraint ck_crm_dose_sealed check ((medicine_ciphertext is null) = (medicine_nonce is null)
        and (medicine_ciphertext is null) = (medicine_wrapped_key is null) and (medicine_ciphertext is null) = (medicine_key_id is null)),
    -- A withdrawn consent stops the reminders and erases what was kept about the medicine.
    constraint ck_crm_dose_withdrawn check (withdrawn_at is null or (not active and medicine_ciphertext is null))
);
create index ix_crm_dose_plan_tenant on crm_dose_plan (tenant_id, active, end_date);
create index ix_crm_dose_plan_party on crm_dose_plan (tenant_id, party_id);

alter table crm_dose_setting enable row level security;
create policy tenant_isolation on crm_dose_setting using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table crm_dose_plan enable row level security;
create policy tenant_isolation on crm_dose_plan using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

alter table crm_message_log drop constraint ck_crm_message_kind,
    add constraint ck_crm_message_kind
        check (kind in ('REFILL', 'BIRTHDAY', 'ANNIVERSARY', 'FESTIVAL', 'CAMPAIGN', 'INVOICE', 'DOSE'));

insert into permission (code, description) values
    ('crm.dose.view', 'See patients'' dose reminders'),
    ('crm.dose.manage', 'Set up, change and stop dose reminders, with the patient''s consent');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.dose.view'), ('OWNER', 'crm.dose.manage'),
    ('BRANCH_MANAGER', 'crm.dose.view'), ('BRANCH_MANAGER', 'crm.dose.manage'),
    ('PHARMACIST', 'crm.dose.view'), ('PHARMACIST', 'crm.dose.manage');
