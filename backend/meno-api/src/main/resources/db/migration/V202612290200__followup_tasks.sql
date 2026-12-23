-- CRM-06: things the staff must follow up with a customer.
create table followup_task (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    party_id   uuid         references party (id),
    title      varchar(200) not null,
    due_date   date         not null,
    assignee   varchar(100),
    done       boolean      not null default false,
    done_at    timestamptz,
    created_at timestamptz  not null,
    created_by uuid,
    updated_at timestamptz  not null,
    updated_by uuid,
    version    bigint       not null default 0,
    constraint ck_followup_title check (length(btrim(title)) > 0),
    constraint ck_followup_done check (done = (done_at is not null))
);
create index ix_followup_tenant on followup_task (tenant_id, done, due_date);
alter table followup_task enable row level security;
create policy tenant_isolation on followup_task using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('crm.reminder.view', 'Open customer reminders');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.reminder.view'), ('BRANCH_MANAGER', 'crm.reminder.view'), ('BILLING_OPERATOR', 'crm.reminder.view'), ('PHARMACIST', 'crm.reminder.view');
insert into permission (code, description) values ('crm.followup.manage', 'Add and close follow-ups');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.followup.manage'), ('BRANCH_MANAGER', 'crm.followup.manage'), ('BILLING_OPERATOR', 'crm.followup.manage'), ('PHARMACIST', 'crm.followup.manage');
