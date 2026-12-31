-- reporting: the home dashboard (/dashboard, RPT-01, DSH-01, DSH-08, ANX-05).
-- * dashboard_widget is the widget library (DSH-08): a platform list (no tenant, like report_type), one row per widget,
--   each naming the permission that lets a person see it. A role never decides what shows; the permission does, so a
--   custom role gets exactly the widgets its permissions allow.
-- * dashboard_landing is where each person opens the app (DSH-01): the first row, in order, whose permission the person
--   holds wins; the last row (no permission) is the fallback. Dashboards are configuration, not code branches.
-- * reporting.dashboard.view puts a person on the home dashboard itself; reporting.margin.view guards the margin figure
--   (ROLES_AND_DASHBOARDS.md: margins are permission-gated in the API response).
-- Limits and windows (fast / slow moving days, how big a change is worth a sentence) are configuration in
-- application.yml (meno.reporting.home.*), not columns here.

insert into permission (code, description) values
    ('reporting.dashboard.view', 'Open the home dashboard as the landing page'),
    ('reporting.margin.view', 'See gross margin on the dashboard');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.dashboard.view'),
    ('ADMIN', 'reporting.dashboard.view'),
    ('BRANCH_MANAGER', 'reporting.dashboard.view'),
    ('OWNER', 'reporting.margin.view');

create table dashboard_widget (
    code             varchar(40)  primary key,
    sort_order       integer      not null unique,
    group_label      varchar(40)  not null,
    label            varchar(60)  not null,
    kind             varchar(10)  not null,
    permission_code  varchar(100) not null references permission (code),
    route            varchar(120) not null,
    is_active        boolean      not null default true,
    constraint ck_dashboard_widget_code check (code ~ '^[A-Z][A-Z_]{1,39}$'),
    constraint ck_dashboard_widget_kind check (kind in ('MONEY', 'COUNT', 'LIST')),
    constraint ck_dashboard_widget_route check (route ~ '^/[a-z0-9-]+(/[a-z0-9-]+)*$')
);

insert into dashboard_widget (code, sort_order, group_label, label, kind, permission_code, route) values
    ('TODAY_SALES',        1, 'Sales',     'Today''s sales',        'MONEY', 'reporting.sales.view',     '/sales/invoices'),
    ('NET_SALES',          2, 'Sales',     'Net sales',             'MONEY', 'finance.reports.view',     '/sales/credit-notes'),
    ('INVOICES',           3, 'Sales',     'Bills today',           'COUNT', 'sales.dashboard.view',     '/sales/invoices'),
    ('GROSS_MARGIN',       4, 'Sales',     'Gross margin',          'MONEY', 'reporting.margin.view',    '/dashboard/branches'),
    ('CASH_COLLECTION',    5, 'Money',     'Collected today',       'MONEY', 'finance.reports.view',     '/dashboard/finance'),
    ('CREDIT_SALES',       6, 'Money',     'Credit sales',          'MONEY', 'finance.reports.view',     '/dashboard/finance'),
    ('RECEIVABLES',        7, 'Money',     'Receivables',           'MONEY', 'finance.reports.view',     '/dashboard/finance'),
    ('PAYABLES',           8, 'Money',     'Payables',              'MONEY', 'finance.reports.view',     '/dashboard/finance'),
    ('TODAY_PURCHASES',    9, 'Purchase',  'Today''s purchases',    'MONEY', 'purchase.dashboard.view',  '/purchase/invoices'),
    ('LOW_STOCK',         10, 'Stock',     'Low stock',             'COUNT', 'inventory.dashboard.view', '/inventory/low-stock'),
    ('NEAR_EXPIRY',       11, 'Stock',     'Near expiry',           'COUNT', 'inventory.dashboard.view', '/inventory/expiry'),
    ('EXPIRED',           12, 'Stock',     'Expired',               'COUNT', 'inventory.dashboard.view', '/inventory/expired'),
    ('FAST_MOVING',       13, 'Stock',     'Fast-moving',           'LIST',  'reporting.sales.view',     '/sales/invoices'),
    ('SLOW_MOVING',       14, 'Stock',     'Slow-moving',           'COUNT', 'inventory.dashboard.view', '/inventory/stock'),
    ('BRANCH_PERFORMANCE',15, 'Branches',  'Branch performance',    'LIST',  'reporting.branch.view',    '/dashboard/branches');

create table dashboard_landing (
    sort_order       integer      primary key,
    permission_code  varchar(100) references permission (code),
    route            varchar(120) not null,
    constraint ck_dashboard_landing_route check (route ~ '^/[a-z0-9-]+(/[a-z0-9-]+)*$')
);
-- Exactly one row may be the fallback (no permission), and it is the last one.
create unique index ux_dashboard_landing_fallback on dashboard_landing ((permission_code is null)) where permission_code is null;

insert into dashboard_landing (sort_order, permission_code, route) values
    (1, 'reporting.dashboard.view', '/dashboard'),
    (2, 'sales.wholesale.view',     '/dashboard/wholesale'),
    (3, 'finance.reports.view',     '/dashboard/finance'),
    (4, 'inventory.dashboard.view', '/dashboard/inventory'),
    (5, 'sales.invoice.create',     '/sales/pos'),
    (6, 'audit.log.view',           '/reports/audit'),
    (99, null,                      '/dashboard');
