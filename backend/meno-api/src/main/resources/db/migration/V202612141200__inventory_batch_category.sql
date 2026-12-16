-- inventory: Batch category master (/masters/batch-categories, IJX-03). A small list the pharmacy makes for itself
-- ("cold chain", "high value", ...), so batches can be grouped for reporting. Only the list is built here: giving a
-- batch a category and reporting by category touch the stock ledger tables and the reports, and come later (the batch
-- table is NOT changed by this migration). No rows are seeded: every business creates its own.
-- The code is stored upper-case by the service and cannot change after it is created; it is unique per business whatever
-- the case. The name is unique per business ignoring case and spaces ("Cold chain" and "COLDCHAIN" are the same name).
-- A category is never deleted, only made inactive. Access uses inventory.batchcategory.view / .manage (below).
-- All limits and role grants are the builder's choice, Prakalya to confirm.

create table batch_category (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    code            varchar(30)   not null,
    name            varchar(100)  not null,
    description     varchar(300),
    is_active       boolean       not null default true,
    -- A retried create with the same Idempotency-Key returns the first category.
    idempotency_key uuid,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    -- Letters, digits, hyphen, underscore and slash, upper-case (the service upper-cases what was typed).
    constraint ck_batch_category_code check (code ~ '^[A-Z0-9/_-]{1,30}$'),
    constraint ck_batch_category_name check (length(name) between 1 and 100 and name = btrim(name)
        and name !~ '[[:cntrl:]]' and name !~ '\s{2,}'),
    constraint ck_batch_category_description check (description is null
        or (length(description) between 1 and 300 and description = btrim(description)
            and description !~ '[[:cntrl:]]')),
    constraint uq_batch_category_code unique (tenant_id, code),
    constraint uq_batch_category_tenant_id unique (id, tenant_id)
);
create unique index ux_batch_category_name on batch_category (tenant_id, lower(regexp_replace(name, '\s', '', 'g')));
create unique index ux_batch_category_idempotency on batch_category (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_batch_category_tenant_active on batch_category (tenant_id, is_active);

alter table batch_category enable row level security;
create policy tenant_isolation on batch_category using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Permissions (ADR-0014). PAGES.md: Batch categories is for OW IM.
--   inventory.batchcategory.view    see the batch categories      OWNER, INVENTORY_MANAGER
--   inventory.batchcategory.manage  add, change, deactivate       OWNER, INVENTORY_MANAGER
insert into permission (code, description) values
    ('inventory.batchcategory.view', 'See batch categories such as cold chain and high value'),
    ('inventory.batchcategory.manage', 'Add, change and deactivate batch categories');

insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.batchcategory.view'),
    ('INVENTORY_MANAGER', 'inventory.batchcategory.view'),
    ('OWNER', 'inventory.batchcategory.manage'),
    ('INVENTORY_MANAGER', 'inventory.batchcategory.manage');
