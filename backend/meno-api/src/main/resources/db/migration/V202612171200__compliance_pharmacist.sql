-- Pharmacist master (/compliance/pharmacists, CMP-04): the pharmacy's authorised (registered) pharmacists, the list
-- counter billing will later choose the pharmacist on duty from (billing does not exist yet, so nothing is recorded on
-- a bill). Owned by the compliance module. Registration no. + state council are required and unique together per
-- tenant. The valid-until date is a record only: the registration-validity rule is unconfirmed, so nothing is blocked.
-- A pharmacist is not linked to a login (app_user) and is separate from the "pharmacist in charge" captured at
-- onboarding. Nothing is seeded.

create table pharmacist (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    name          varchar(100) not null,
    reg_no        varchar(40)  not null,
    council_state char(2)      not null references state (code),
    qualification varchar(40),
    phone         varchar(10),
    branch_id     uuid,
    valid_until   date,
    notes         varchar(200),
    is_active     boolean      not null default true,
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint ck_pharmacist_name check (name = btrim(name) and length(name) between 1 and 100
        and name !~ '[[:cntrl:]]'),
    constraint ck_pharmacist_reg_no check (reg_no = btrim(reg_no) and length(reg_no) between 1 and 40
        and reg_no !~ '[[:cntrl:]]'),
    constraint ck_pharmacist_qualification check (qualification is null
        or (qualification = btrim(qualification) and length(qualification) between 1 and 40
            and qualification !~ '[[:cntrl:]]')),
    constraint ck_pharmacist_phone check (phone is null or phone ~ '^[6-9][0-9]{9}$'),
    constraint ck_pharmacist_notes check (notes is null
        or (notes = btrim(notes) and length(notes) between 1 and 200 and notes !~ '[[:cntrl:]]')),
    constraint uq_pharmacist_tenant_id unique (id, tenant_id),
    constraint fk_pharmacist_branch_tenant foreign key (branch_id, tenant_id) references branch (id, tenant_id)
);

-- One pharmacist per registration number and council, whatever the case or spacing.
create unique index ux_pharmacist_tenant_registration
    on pharmacist (tenant_id, council_state, lower(regexp_replace(reg_no, '\s', '', 'g')));
create index ix_pharmacist_tenant_name on pharmacist (tenant_id, lower(name), id);
create index ix_pharmacist_tenant_branch on pharmacist (tenant_id, branch_id) where branch_id is not null;

alter table pharmacist enable row level security;
create policy tenant_isolation on pharmacist using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('compliance.pharmacist.view', 'See the list of registered pharmacists'),
    ('compliance.pharmacist.manage', 'Add and change registered pharmacists');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.pharmacist.view'),
    ('OWNER', 'compliance.pharmacist.manage'),
    ('BRANCH_MANAGER', 'compliance.pharmacist.view');
