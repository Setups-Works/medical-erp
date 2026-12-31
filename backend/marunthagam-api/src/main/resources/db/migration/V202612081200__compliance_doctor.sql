-- Doctor master (/masters/doctors, PTY-05 + PTY-32): the prescribers a pharmacy records, for prescriptions and
-- doctor-wise reports later. Owned by the compliance module. Registration no. + state council are unique together
-- (PTY-32); they are given together or not at all (whether Schedule H1 requires them is still unconfirmed, so the
-- master does not force them). The address is optional, but once started needs line 1, PIN, state and city (as
-- party_address). Nothing is seeded.

create table doctor (
    id             uuid         primary key,
    tenant_id      uuid         not null references tenant (id),
    name           varchar(200) not null,
    qualification  varchar(100),
    reg_no         varchar(40),
    council_state  char(2)      references state (code),
    specialisation varchar(100),
    clinic         varchar(200),
    phone          varchar(10),
    address_line1  varchar(200),
    address_line2  varchar(200),
    pincode        varchar(6),
    state_code     char(2)      references state (code),
    district       varchar(100),
    city           varchar(100),
    is_active      boolean      not null default true,
    created_at     timestamptz  not null,
    created_by     uuid,
    updated_at     timestamptz  not null,
    updated_by     uuid,
    version        bigint       not null default 0,
    constraint ck_doctor_name check (name = btrim(name) and length(name) between 1 and 200 and name !~ '[[:cntrl:]]'),
    constraint ck_doctor_qualification check (qualification is null
        or (length(btrim(qualification)) between 1 and 100 and qualification !~ '[[:cntrl:]]')),
    constraint ck_doctor_reg_no check (reg_no is null
        or (length(btrim(reg_no)) between 1 and 40 and reg_no !~ '[[:cntrl:]]')),
    constraint ck_doctor_registration check ((reg_no is null) = (council_state is null)),
    constraint ck_doctor_specialisation check (specialisation is null
        or (length(btrim(specialisation)) between 1 and 100 and specialisation !~ '[[:cntrl:]]')),
    constraint ck_doctor_clinic check (clinic is null
        or (length(btrim(clinic)) between 1 and 200 and clinic !~ '[[:cntrl:]]')),
    constraint ck_doctor_phone check (phone is null or phone ~ '^[6-9][0-9]{9}$'),
    constraint ck_doctor_line1 check (address_line1 is null
        or (length(btrim(address_line1)) between 1 and 200 and address_line1 !~ '[[:cntrl:]]')),
    constraint ck_doctor_line2 check (address_line2 is null
        or (length(btrim(address_line2)) between 1 and 200 and address_line2 !~ '[[:cntrl:]]')),
    constraint ck_doctor_pincode check (pincode is null or pincode ~ '^[1-9][0-9]{5}$'),
    constraint ck_doctor_district check (district is null
        or (length(btrim(district)) between 1 and 100 and district !~ '[[:cntrl:]]')),
    constraint ck_doctor_city check (city is null
        or (length(btrim(city)) between 1 and 100 and city !~ '[[:cntrl:]]')),
    constraint ck_doctor_address check (
        (address_line1 is not null and pincode is not null and state_code is not null and city is not null)
        or (address_line1 is null and address_line2 is null and pincode is null and state_code is null
            and district is null and city is null)),
    constraint uq_doctor_tenant_id unique (id, tenant_id)
);

-- One doctor per registration number and council, whatever the case or spacing (PTY-32).
create unique index ux_doctor_tenant_registration
    on doctor (tenant_id, council_state, lower(regexp_replace(reg_no, '\s', '', 'g'))) where reg_no is not null;
create index ix_doctor_tenant_name on doctor (tenant_id, lower(name), id);

alter table doctor enable row level security;
create policy tenant_isolation on doctor using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission_module (code, label, sort_order) values ('compliance', 'Compliance', 10);
insert into permission (code, description) values
    ('compliance.doctor.view', 'See the doctor master'),
    ('compliance.doctor.manage', 'Add and change doctors');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.doctor.view'),
    ('OWNER', 'compliance.doctor.manage'),
    ('BRANCH_MANAGER', 'compliance.doctor.view'),
    ('BRANCH_MANAGER', 'compliance.doctor.manage'),
    ('PHARMACIST', 'compliance.doctor.view'),
    ('PHARMACIST', 'compliance.doctor.manage');
