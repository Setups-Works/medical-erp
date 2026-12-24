-- PLT-38: a business's practice copy. It is an ordinary tenant that may send nothing.
create table tenant_sandbox (
    tenant_id        uuid        primary key references tenant (id),
    source_tenant_id uuid        not null references tenant (id),
    owner_email      varchar(254) not null,
    created_at       timestamptz not null,
    created_by       uuid,
    constraint uq_tenant_sandbox_source unique (source_tenant_id),
    constraint ck_tenant_sandbox_other check (tenant_id <> source_tenant_id)
);
alter table tenant_sandbox enable row level security;
create policy tenant_isolation on tenant_sandbox
    using (tenant_id = app_current_tenant() or source_tenant_id = app_current_tenant() or app_rls_bypass())
    with check (source_tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values ('tenancy.sandbox.manage', 'Create a practice copy of the business');
insert into role_permission (role, permission_code) values ('OWNER', 'tenancy.sandbox.manage');
