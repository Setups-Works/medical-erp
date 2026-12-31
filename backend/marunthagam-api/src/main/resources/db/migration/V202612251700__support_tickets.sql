-- ADM-11 / ADM-17: help articles, support tickets to the MENO team, and response / resolution targets per priority and
-- plan. plan_code '*' is every plan without its own row. Hours are data: MENO changes a row, never code.
create table support_sla (
    plan_code      varchar(40) not null,
    priority       varchar(8)  not null,
    label          varchar(40) not null,
    response_hours integer     not null,
    resolve_hours  integer     not null,
    sort_order     integer     not null,
    primary key (plan_code, priority),
    constraint ck_support_sla_priority check (priority in ('URGENT', 'HIGH', 'NORMAL', 'LOW')),
    constraint ck_support_sla_hours check (response_hours > 0 and resolve_hours >= response_hours)
);
insert into support_sla (plan_code, priority, label, response_hours, resolve_hours, sort_order) values
    ('*', 'URGENT', 'Urgent: billing has stopped', 1, 8, 10),
    ('*', 'HIGH', 'High: a main task is blocked', 4, 24, 20),
    ('*', 'NORMAL', 'Normal', 8, 72, 30),
    ('*', 'LOW', 'Low: a question or idea', 24, 168, 40);

create table help_article (
    slug       varchar(60)   primary key,
    category   varchar(60)   not null,
    title      varchar(150)  not null,
    body       varchar(4000) not null,
    sort_order integer       not null default 0
);
insert into help_article (slug, category, title, body, sort_order) values
    ('keyboard-billing', 'Billing', 'Bill with the keyboard', 'The counter billing screen works with the keyboard and a barcode scanner. The function keys are shown on the screen itself.', 10),
    ('returns', 'Billing', 'Correct a posted bill', 'A posted bill is never edited. Raise a sales return, which creates a credit note.', 20),
    ('stock-mismatch', 'Stock', 'Stock does not match the shelf', 'Do a stock count or a stock adjustment. Data health under Administration lists batches that differ from the ledger.', 30),
    ('users', 'Administration', 'Add a person', 'Invite the person under Administration, Users, and choose their role and branches.', 40),
    ('sessions', 'Administration', 'Sign out a lost device', 'Login history lists where you are signed in and lets you sign the others out.', 50);

create table support_ticket (
    id                uuid         primary key,
    tenant_id         uuid         not null references tenant (id),
    number            bigint       generated always as identity,
    subject           varchar(150) not null,
    priority          varchar(8)   not null,
    status            varchar(10)  not null default 'OPEN',
    opened_by         uuid         not null,
    created_at        timestamptz  not null,
    updated_at        timestamptz  not null,
    respond_by        timestamptz  not null,
    resolve_by        timestamptz  not null,
    first_response_at timestamptz,
    resolved_at       timestamptz,
    escalated_at      timestamptz,
    rating            integer,
    rating_comment    varchar(500),
    version           bigint       not null default 0,
    constraint uq_support_ticket_number unique (number),
    constraint uq_support_ticket_tenant unique (id, tenant_id),
    constraint ck_support_ticket_priority check (priority in ('URGENT', 'HIGH', 'NORMAL', 'LOW')),
    constraint ck_support_ticket_status check (status in ('OPEN', 'WAITING', 'RESOLVED')),
    constraint ck_support_ticket_resolved check ((status = 'RESOLVED') = (resolved_at is not null)),
    constraint ck_support_ticket_rating check (rating between 1 and 5)
);
create index ix_support_ticket_tenant on support_ticket (tenant_id, created_at desc);

create table support_ticket_message (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    ticket_id   uuid          not null,
    from_staff  boolean       not null,
    author_name varchar(200)  not null,
    body        varchar(4000) not null,
    created_at  timestamptz   not null,
    constraint fk_support_ticket_message foreign key (ticket_id, tenant_id) references support_ticket (id, tenant_id),
    constraint ck_support_ticket_message_body check (length(btrim(body)) > 0)
);
create index ix_support_ticket_message on support_ticket_message (tenant_id, ticket_id, created_at);

alter table support_ticket enable row level security;
create policy tenant_or_platform on support_ticket
    using (tenant_id = app_current_tenant() or app_platform() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_platform() or app_rls_bypass());
alter table support_ticket_message enable row level security;
create policy tenant_or_platform on support_ticket_message
    using (tenant_id = app_current_tenant() or app_platform() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_platform() or app_rls_bypass());

insert into permission (code, description) values ('tenancy.support.use', 'Ask the MENO team for help');
insert into role_permission (role, permission_code) select code, 'tenancy.support.use' from role;
insert into platform_permission (code, label, sort_order) values
    ('platform.support.manage', 'Answer businesses'' support tickets', 830);
insert into platform_user_permission (user_id, permission_code)
    select user_id, 'platform.support.manage' from platform_user_permission
    where permission_code = 'platform.customer.manage'
    on conflict do nothing;
