-- Custom fields on items, parties and documents (PLT-30): fields a business defines for itself (text, number, date, list), with
-- required / searchable / printable switches, and the values saved against records.

-- Where a field can be put. Reference data shared by every business; lock_expr is a boolean test on the record's own row that is true
-- once the record may no longer change (a posted document), so its values are fixed with it.
create table custom_field_target (
    code        varchar(30)  primary key,
    label       varchar(80)  not null,
    table_name  varchar(60)  not null,
    lock_expr   varchar(80),
    sort_order  integer      not null default 0,
    constraint ck_custom_target_code check (code ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_custom_target_table check (table_name ~ '^[a-z][a-z_]{1,59}$')
);
insert into custom_field_target (code, label, table_name, lock_expr, sort_order) values
    ('ITEM', 'Items', 'item', null, 10),
    ('PARTY', 'Customers and suppliers', 'party', null, 20),
    ('SALES_INVOICE', 'Sales invoices', 'sales_invoice', 'status <> ''DRAFT''', 30),
    ('PURCHASE_INVOICE', 'Purchase bills', 'purchase_invoice', 'status <> ''DRAFT''', 40),
    ('SALES_ORDER', 'Sales orders', 'sales_order', 'status <> ''DRAFT''', 50),
    ('PURCHASE_ORDER', 'Purchase orders', 'purchase_order', 'status <> ''DRAFT''', 60);

create table custom_field_def (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    target      varchar(30)   not null references custom_field_target (code),
    key         varchar(30)   not null,
    label       varchar(60)   not null,
    type        varchar(8)    not null,
    options     jsonb,
    required    boolean       not null default false,
    searchable  boolean       not null default false,
    printable   boolean       not null default false,
    is_active   boolean       not null default true,
    sort_order  integer       not null default 0,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_custom_field_key check (key ~ '^[a-z][a-z0-9_]{1,29}$'),
    constraint ck_custom_field_label check (length(trim(label)) between 1 and 60),
    constraint ck_custom_field_type check (type in ('TEXT', 'NUMBER', 'DATE', 'LIST')),
    -- A list has between 2 and 50 choices; no other type has any.
    constraint ck_custom_field_options check ((type = 'LIST') = (options is not null) and (options is null or (jsonb_typeof(options) = 'array' and jsonb_array_length(options) between 2 and 50))),
    constraint uq_custom_field_key unique (tenant_id, target, key),
    constraint uq_custom_field_id_tenant unique (id, tenant_id)
);
create unique index uq_custom_field_label on custom_field_def (tenant_id, target, lower(label));
create index ix_custom_field_tenant_target on custom_field_def (tenant_id, target, sort_order);

create table custom_field_value (
    field_id     uuid          not null,
    record_id    uuid          not null,
    tenant_id    uuid          not null references tenant (id),
    value_text   varchar(500),
    value_number numeric(18,4),
    value_date   date,
    updated_at   timestamptz   not null,
    updated_by   uuid,
    version      bigint        not null default 0,
    primary key (field_id, record_id),
    constraint fk_custom_value_field foreign key (field_id, tenant_id) references custom_field_def (id, tenant_id),
    constraint ck_custom_value_one check ((value_text is not null)::int + (value_number is not null)::int + (value_date is not null)::int = 1)
);
create index ix_custom_value_record on custom_field_value (tenant_id, record_id);
create index ix_custom_value_text on custom_field_value (tenant_id, field_id, lower(value_text));

alter table custom_field_def enable row level security;
create policy tenant_isolation on custom_field_def using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table custom_field_value enable row level security;
create policy tenant_isolation on custom_field_value using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('customfield.field.view', 'See the custom fields and the values saved on records'),
    ('customfield.value.edit', 'Fill in custom field values on records'),
    ('customfield.field.manage', 'Define, change and switch off custom fields');
insert into role_permission (role, permission_code) values
    ('OWNER', 'customfield.field.view'), ('OWNER', 'customfield.value.edit'), ('OWNER', 'customfield.field.manage'),
    ('ADMIN', 'customfield.field.view'), ('ADMIN', 'customfield.value.edit'),
    ('BRANCH_MANAGER', 'customfield.field.view'), ('BRANCH_MANAGER', 'customfield.value.edit'),
    ('INVENTORY_MANAGER', 'customfield.field.view'), ('INVENTORY_MANAGER', 'customfield.value.edit'),
    ('ACCOUNTANT', 'customfield.field.view'), ('ACCOUNTANT', 'customfield.value.edit'),
    ('PHARMACIST', 'customfield.field.view'),
    ('BILLING_OPERATOR', 'customfield.field.view'), ('BILLING_OPERATOR', 'customfield.value.edit'),
    ('CASHIER', 'customfield.field.view');
