-- sales: document masters (DOC-04): salesmen / agents, transporters, terms & conditions, narrations and modes of payment.
-- The masters that sales and purchase documents pick from. One page shows them (/masters/salesmen); later pages
-- (/masters/transporters PTY-26, /admin/payment-modes ADM-02, the print designer DOC-05) read the same tables.
--
-- Builder's rules, Prakalya to confirm: nothing is seeded (the docs give no default lists); nothing is deleted, only made
-- inactive; a name / title / text is unique per business ignoring case and extra spaces; a salesman or payment mode
-- also has a short code, unique per business; a salesman's commission is a percent from 0 to 100 with up to 2
-- decimals, empty = none set; a transporter's GSTIN (optional) follows the GSTIN rule; payment_mode has no kind or
-- ledger yet (they come with ADM-02 / accounting). Access: sales.master.view / sales.master.manage.

create table salesman (
    id                  uuid          primary key,
    tenant_id           uuid          not null references tenant (id),
    code                varchar(10)   not null,
    name                varchar(100)  not null,
    mobile              varchar(16),
    email               varchar(254),
    commission_percent  numeric(5,2),
    is_active           boolean       not null default true,
    created_at          timestamptz   not null,
    created_by          uuid,
    updated_at          timestamptz   not null,
    updated_by          uuid,
    version             bigint        not null default 0,
    constraint ck_salesman_code check (code ~ '^[A-Z0-9]{1,10}$'),
    constraint ck_salesman_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint ck_salesman_mobile check (mobile is null or mobile ~ '^\+91[6-9][0-9]{9}$'),
    constraint ck_salesman_email check (email is null or (email = lower(btrim(email)) and email ~ '^[^@\s]+@[^@\s]+$')),
    constraint ck_salesman_commission check (commission_percent is null or commission_percent between 0 and 100),
    constraint uq_salesman_code unique (tenant_id, code)
);
create index ix_salesman_name on salesman (tenant_id, lower(name));

create table transporter (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    name        varchar(200)  not null,
    gstin       varchar(15),
    mobile      varchar(16),
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_transporter_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint ck_transporter_gstin check (gstin is null or gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'),
    constraint ck_transporter_mobile check (mobile is null or mobile ~ '^\+91[6-9][0-9]{9}$')
);
create unique index ux_transporter_name on transporter (tenant_id, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));

create table terms_condition (
    id          uuid           primary key,
    tenant_id   uuid           not null references tenant (id),
    title       varchar(100)   not null,
    body        varchar(2000)  not null,
    is_active   boolean        not null default true,
    created_at  timestamptz    not null,
    created_by  uuid,
    updated_at  timestamptz    not null,
    updated_by  uuid,
    version     bigint         not null default 0,
    constraint ck_terms_condition_title check (title = btrim(title) and char_length(title) >= 1 and title !~ '[[:cntrl:]]'),
    constraint ck_terms_condition_body check (body = btrim(body) and char_length(body) >= 1)
);
create unique index ux_terms_condition_title on terms_condition (tenant_id, lower(regexp_replace(btrim(title), '\s+', ' ', 'g')));

create table narration (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    text        varchar(200)  not null,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_narration_text check (text = btrim(text) and char_length(text) >= 1 and text !~ '[[:cntrl:]]')
);
create unique index ux_narration_text on narration (tenant_id, lower(regexp_replace(btrim(text), '\s+', ' ', 'g')));

create table payment_mode (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    code        varchar(10)   not null,
    name        varchar(60)   not null,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_payment_mode_code check (code ~ '^[A-Z0-9]{1,10}$'),
    constraint ck_payment_mode_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint uq_payment_mode_code unique (tenant_id, code)
);
create unique index ux_payment_mode_name on payment_mode (tenant_id, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));

alter table salesman enable row level security;
create policy tenant_isolation on salesman using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table transporter enable row level security;
create policy tenant_isolation on transporter using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table terms_condition enable row level security;
create policy tenant_isolation on terms_condition using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table narration enable row level security;
create policy tenant_isolation on narration using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table payment_mode enable row level security;
create policy tenant_isolation on payment_mode using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The page lists OW WM; there is no wholesale-manager role in the seed yet. The owner manages; the branch manager
-- and accountant can look (commission and payment modes are reconciled in accounts).
insert into permission (code, description) values
    ('sales.master.view', 'See salesmen, transporters, terms, narrations and payment modes'),
    ('sales.master.manage', 'Add and change salesmen, transporters, terms, narrations and payment modes');

insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.master.view'),
    ('OWNER', 'sales.master.manage'),
    ('BRANCH_MANAGER', 'sales.master.view'),
    ('ACCOUNTANT', 'sales.master.view');
