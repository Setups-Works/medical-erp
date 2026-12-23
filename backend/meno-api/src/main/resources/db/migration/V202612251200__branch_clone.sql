-- Clone set-up (PLT-31): a record of each time one branch's set-up was copied to another, with what was copied.
create table branch_clone (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    source_branch_id uuid         not null references branch (id),
    target_branch_id uuid         not null references branch (id),
    kinds            jsonb        not null,
    result           jsonb        not null,
    copied_total     bigint       not null,
    cloned_by        uuid         not null,
    cloned_at        timestamptz  not null,
    constraint ck_branch_clone_different check (source_branch_id <> target_branch_id),
    constraint ck_branch_clone_kinds check (jsonb_typeof(kinds) = 'array' and jsonb_array_length(kinds) >= 1),
    constraint ck_branch_clone_total check (copied_total >= 0)
);
create index ix_branch_clone_tenant on branch_clone (tenant_id, cloned_at desc);
alter table branch_clone enable row level security;
create policy tenant_isolation on branch_clone using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('tenancy.clone.view', 'See what can be cloned between branches and the history of clones'),
    ('tenancy.clone.manage', 'Copy one branch''s set-up (number series, warehouses, counters, racks, people) to another branch');
insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.clone.view'), ('OWNER', 'tenancy.clone.manage'), ('ADMIN', 'tenancy.clone.view');
