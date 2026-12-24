-- reporting: the Reports centre (RPT-13): the catalogue of reports, and each person's favourites, recent reports and
-- saved filters.
--
-- report_type is a platform list (no tenant, like alert_rule_type): one row per report screen that exists. A report
-- adds its own row in the migration that ships its screen, so the catalogue never lists a report that cannot be
-- opened. Who may open a report is the permission it names, never a role. The per-person tables are personal
-- preferences (not business data): rows belong to one person inside a tenant.
--
-- ⚠ Limits (name 2 to 60, search up to 100, 20 saved filters per report, 8 recent) are this task's own choices;
-- Prakalya (BA) to confirm.

create table report_type (
    code                 varchar(40)  primary key,
    sort_order           integer      not null unique,
    group_label          varchar(40)  not null,
    label                varchar(60)  not null,
    description          varchar(200) not null,
    route                varchar(120) not null,
    permission_code      varchar(100) not null references permission (code),
    -- What a saved filter on this report may carry; true only where the screen reads it from the address.
    supports_date_range  boolean      not null default false,
    supports_search      boolean      not null default false,
    constraint ck_report_type_code check (code ~ '^[A-Z][A-Z_]{1,39}$'),
    constraint ck_report_type_route check (route ~ '^/reports(/[a-z0-9-]+)*$')
);

insert into report_type (code, sort_order, group_label, label, description, route, permission_code,
                         supports_date_range, supports_search) values
    ('PURCHASE_HISTORY', 1, 'Purchase', 'Purchase history', 'Every purchase invoice, with item-wise totals.', '/reports/purchase', 'reporting.purchase.view', true, true),
    ('PURCHASE_SUPPLIERS', 2, 'Purchase', 'Supplier-wise purchase', 'What you bought from each supplier.', '/reports/purchase/suppliers', 'reporting.purchase.view', true, false),
    ('STOCK', 3, 'Stock', 'Stock report', 'Stock position by medicine and branch.', '/reports/stock', 'inventory.stock.view', false, false),
    ('EXPIRY', 4, 'Stock', 'Expiry report', 'Batches that are expired or about to expire.', '/reports/expiry', 'inventory.stock.view', false, false),
    ('AUDIT', 5, 'Administration', 'Audit report', 'Who changed what, and when.', '/reports/audit', 'audit.log.view', false, false);

create table report_favourite (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenant (id),
    user_id      uuid         not null references app_user (id),
    report_code  varchar(40)  not null references report_type (code),
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null default 0,
    constraint uq_report_favourite unique (tenant_id, user_id, report_code)
);

create table report_recent (
    tenant_id       uuid         not null references tenant (id),
    user_id         uuid         not null references app_user (id),
    report_code     varchar(40)  not null references report_type (code),
    last_opened_at  timestamptz  not null,
    primary key (tenant_id, user_id, report_code)
);
create index ix_report_recent_user on report_recent (tenant_id, user_id, last_opened_at desc);

create table report_saved_filter (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenant (id),
    user_id      uuid         not null references app_user (id),
    report_code  varchar(40)  not null references report_type (code),
    name         varchar(60)  not null,
    date_from    date,
    date_to      date,
    search       varchar(100),
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null default 0,
    constraint ck_report_saved_filter_name check (name = btrim(name) and char_length(name) >= 2),
    constraint ck_report_saved_filter_range check (date_from is null or date_to is null or date_from <= date_to),
    constraint ck_report_saved_filter_search check (search is null or (search = btrim(search) and char_length(search) >= 2)),
    -- A filter that filters nothing is not worth saving.
    constraint ck_report_saved_filter_something check (date_from is not null or date_to is not null or search is not null)
);
create unique index uq_report_saved_filter_name on report_saved_filter (tenant_id, user_id, report_code, lower(name));
create index ix_report_saved_filter_user on report_saved_filter (tenant_id, user_id, created_at desc, id);

alter table report_favourite enable row level security;
create policy tenant_isolation on report_favourite using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table report_recent enable row level security;
create policy tenant_isolation on report_recent using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table report_saved_filter enable row level security;
create policy tenant_isolation on report_saved_filter using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
