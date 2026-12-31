-- Head-office control for chains (PLT-29): what head office manages centrally, which fields an outlet may override (a setting),
-- the pushes of central data to outlets with a log per outlet, and the overrides outlets have set.

-- What can be pushed. Reference data shared by every business; the sources are the tables whose rows are summed up into a push.
create table central_entity (
    code        varchar(20)  primary key,
    label       varchar(80)  not null,
    description varchar(200) not null,
    sort_order  integer      not null default 0,
    constraint ck_central_entity_code check (code ~ '^[A-Z][A-Z_]{1,19}$')
);
create table central_entity_source (
    entity      varchar(20)  not null references central_entity (code),
    table_name  varchar(60)  not null,
    id_expr     varchar(60)  not null,
    label_expr  varchar(120) not null,
    primary key (entity, table_name),
    constraint ck_central_source_table check (table_name ~ '^[a-z][a-z_]{1,59}$'),
    constraint ck_central_source_id check (id_expr ~ '^[a-z_:]+$')
);
-- Fields of an entity an outlet could be allowed to change for itself.
create table central_field (
    entity      varchar(20)  not null references central_entity (code),
    field       varchar(40)  not null,
    label       varchar(80)  not null,
    sort_order  integer      not null default 0,
    primary key (entity, field),
    constraint ck_central_field_name check (field ~ '^[a-zA-Z][a-zA-Z0-9]{1,39}$')
);

insert into central_entity (code, label, description, sort_order) values
    ('ITEM', 'Items, HSN and GST', 'The medicine and product master with its HSN code and GST rate', 10),
    ('PRICE_LIST', 'Price lists', 'Selling price lists', 20),
    ('OFFER', 'Offers and schemes', 'Trade schemes and free-quantity schemes', 30),
    ('USER', 'Users', 'People who can sign in and their roles', 40),
    ('SETTING', 'Settings', 'The business''s settings', 50);
insert into central_entity_source (entity, table_name, id_expr, label_expr) values
    ('ITEM', 'item', 'id::text', 'name'),
    ('PRICE_LIST', 'price_list', 'id::text', 'name'),
    ('OFFER', 'trade_scheme', 'id::text', 'name'),
    ('OFFER', 'free_qty_scheme', 'id::text', '''Free-quantity scheme '' || left(id::text, 8)'),
    ('USER', 'app_user', 'id::text', 'full_name'),
    ('SETTING', 'tenant_setting', 'key', 'key');
insert into central_field (entity, field, label, sort_order) values
    ('ITEM', 'sellingPrice', 'Selling price', 10),
    ('ITEM', 'reorderLevel', 'Reorder level', 20),
    ('ITEM', 'rack', 'Rack or shelf', 30),
    ('ITEM', 'discountPercent', 'Discount given at the counter', 40),
    ('PRICE_LIST', 'rate', 'Rate', 10),
    ('OFFER', 'active', 'Switch the offer on or off', 10),
    ('USER', 'branches', 'Branches a person can work in', 10),
    ('SETTING', 'value', 'The setting''s value', 10);

-- Which fields an outlet may override. No row means not allowed.
create table outlet_override_policy (
    tenant_id   uuid         not null references tenant (id),
    entity      varchar(20)  not null,
    field       varchar(40)  not null,
    allowed     boolean      not null,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    primary key (tenant_id, entity, field),
    constraint fk_outlet_policy_field foreign key (entity, field) references central_field (entity, field)
);

-- One push of an entity to outlets: what it held when pushed (the row count and a digest of every row's id and version).
create table central_push (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenant (id),
    entity       varchar(20)  not null references central_entity (code),
    record_count bigint       not null,
    digest       char(64)     not null,
    note         varchar(200),
    pushed_by    uuid         not null,
    pushed_at    timestamptz  not null,
    constraint ck_central_push_count check (record_count >= 0)
);
create index ix_central_push_tenant on central_push (tenant_id, pushed_at desc);
create table central_push_outlet (
    push_id      uuid         not null references central_push (id),
    tenant_id    uuid         not null references tenant (id),
    branch_id    uuid         not null references branch (id),
    status       varchar(10)  not null,
    delivered_at timestamptz,
    primary key (push_id, branch_id),
    constraint ck_central_push_outlet_status check (status in ('PENDING', 'DELIVERED')),
    constraint ck_central_push_outlet_delivered check ((status = 'DELIVERED') = (delivered_at is not null))
);
create index ix_central_push_outlet_branch on central_push_outlet (tenant_id, branch_id, status);

-- What an outlet has changed for itself, only for fields the policy allows.
create table outlet_override (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    branch_id   uuid          not null references branch (id),
    entity      varchar(20)   not null,
    entity_id   varchar(100)  not null,
    field       varchar(40)   not null,
    value       varchar(200)  not null,
    set_by      uuid          not null,
    set_at      timestamptz   not null,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_outlet_override_field foreign key (entity, field) references central_field (entity, field),
    constraint uq_outlet_override unique (tenant_id, branch_id, entity, entity_id, field),
    constraint ck_outlet_override_value check (length(trim(value)) > 0)
);
create index ix_outlet_override_branch on outlet_override (tenant_id, branch_id, entity);

alter table outlet_override_policy enable row level security;
create policy tenant_isolation on outlet_override_policy using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table central_push enable row level security;
create policy tenant_isolation on central_push using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table central_push_outlet enable row level security;
create policy tenant_isolation on central_push_outlet using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table outlet_override enable row level security;
create policy tenant_isolation on outlet_override using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('central.control.view', 'See what head office pushes to outlets, the push log and the outlets'' overrides'),
    ('central.control.manage', 'Push central data to outlets, choose which fields an outlet may override and clear overrides'),
    ('central.override.set', 'Change a field for your own outlet when head office allows it');
insert into role_permission (role, permission_code) values
    ('OWNER', 'central.control.view'), ('OWNER', 'central.control.manage'), ('OWNER', 'central.override.set'),
    ('BRANCH_MANAGER', 'central.override.set');
