-- CRM-07: support tickets for customer issues beyond complaints: who has it, how urgent, by when, and what happened.
-- Categories and priorities are reference rows (a priority says how many hours there are to resolve it).
create table crm_ticket_category (
    code       varchar(30) primary key,
    label      varchar(80) not null,
    sort_order integer     not null default 0,
    constraint ck_crm_ticket_category_code check (code ~ '^[A-Z][A-Z_]{1,29}$')
);
create table crm_ticket_priority (
    code          varchar(10) primary key,
    label         varchar(40) not null,
    resolve_hours integer     not null,
    sort_order    integer     not null default 0,
    constraint ck_crm_ticket_priority_code check (code ~ '^[A-Z]{1,10}$'),
    constraint ck_crm_ticket_priority_hours check (resolve_hours between 1 and 2160)
);
insert into crm_ticket_category (code, label, sort_order) values
    ('ORDER', 'Order or delivery', 10), ('BILLING', 'Billing or payment', 20), ('PRODUCT', 'Product question or availability', 30),
    ('ACCOUNT', 'Account or credit', 40), ('OTHER', 'Something else', 90);
insert into crm_ticket_priority (code, label, resolve_hours, sort_order) values
    ('LOW', 'Low', 168, 10), ('NORMAL', 'Normal', 72, 20), ('HIGH', 'High', 24, 30), ('URGENT', 'Urgent', 4, 40);

-- The next ticket number of each business.
create table crm_ticket_counter (
    tenant_id   uuid    primary key references tenant (id),
    last_number integer not null
);
create table crm_ticket (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    number      integer       not null,
    party_id    uuid          references party (id),
    invoice_id  uuid          references sales_invoice (id),
    contact     varchar(120)  not null,
    subject     varchar(150)  not null,
    description varchar(2000) not null,
    category    varchar(30)   not null references crm_ticket_category (code),
    priority    varchar(10)   not null references crm_ticket_priority (code),
    status      varchar(12)   not null default 'OPEN',
    assignee_id uuid          references app_user (id),
    due_at      timestamptz   not null,
    resolution  varchar(1000),
    resolved_at timestamptz,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint uq_crm_ticket_number unique (tenant_id, number),
    constraint ck_crm_ticket_contact check (length(btrim(contact)) > 0),
    constraint ck_crm_ticket_subject check (length(btrim(subject)) > 0),
    constraint ck_crm_ticket_status check (status in ('OPEN', 'IN_PROGRESS', 'WAITING', 'RESOLVED', 'CLOSED')),
    constraint ck_crm_ticket_resolution check (status not in ('RESOLVED', 'CLOSED') or (resolution is not null and resolved_at is not null))
);
create index ix_crm_ticket_list on crm_ticket (tenant_id, status, due_at);
create table crm_ticket_note (
    id         uuid          primary key,
    tenant_id  uuid          not null references tenant (id),
    ticket_id  uuid          not null references crm_ticket (id),
    kind       varchar(8)    not null,
    body       varchar(1000) not null,
    created_at timestamptz   not null,
    created_by uuid,
    constraint ck_crm_ticket_note_kind check (kind in ('NOTE', 'CHANGE')),
    constraint ck_crm_ticket_note_body check (length(btrim(body)) > 0)
);
create index ix_crm_ticket_note on crm_ticket_note (tenant_id, ticket_id, created_at);

alter table crm_ticket_counter enable row level security;
create policy tenant_isolation on crm_ticket_counter using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table crm_ticket enable row level security;
create policy tenant_isolation on crm_ticket using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table crm_ticket_note enable row level security;
create policy tenant_isolation on crm_ticket_note using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('crm.ticket.view', 'See support tickets'),
    ('crm.ticket.manage', 'Open, assign, note and resolve support tickets');
insert into role_permission (role, permission_code)
    select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('BILLING_OPERATOR'), ('PHARMACIST')) as r (role)
    cross join (values ('crm.ticket.view'), ('crm.ticket.manage')) as p (code);
