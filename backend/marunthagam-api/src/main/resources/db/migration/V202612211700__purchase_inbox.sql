-- purchase: distributor bills received by email (/purchase/inbox, PUR-21). One private address per business, the
-- supplier a sender belongs to (learned when a person picks it), and one row per bill file received.
create table purchase_inbox (
    tenant_id   uuid         not null primary key references tenant (id),
    token       varchar(40)  not null,
    branch_id   uuid         not null,
    run_as      uuid         not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint uq_purchase_inbox_token unique (token),
    constraint ck_purchase_inbox_token check (token ~ '^[0-9a-f]{32}$'),
    constraint fk_purchase_inbox_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id)
);

create table purchase_inbox_sender (
    tenant_id   uuid         not null references tenant (id),
    email       varchar(254) not null,
    party_id    uuid         not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    primary key (tenant_id, email),
    constraint ck_purchase_inbox_sender_email check (email = lower(btrim(email)) and position('@' in email) > 1),
    constraint fk_purchase_inbox_sender_party foreign key (party_id, tenant_id) references party (id, tenant_id)
);

create table purchase_inbox_bill (
    id                  uuid         not null primary key,
    tenant_id           uuid         not null references tenant (id),
    mail_key            varchar(64)  not null,
    part_no             integer      not null,
    sender              varchar(254) not null,
    subject             varchar(300),
    received_at         timestamptz  not null,
    file_name           varchar(255),
    attachment_id       uuid,
    party_id            uuid,
    status              varchar(20)  not null,
    reasons             jsonb        not null default '[]',
    rate_changes        jsonb        not null default '[]',
    invoice_no          varchar(40),
    invoice_date        date,
    purchase_invoice_id uuid,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null default 0,
    constraint uq_purchase_inbox_bill_mail unique (tenant_id, mail_key, part_no),
    constraint ck_purchase_inbox_bill_status check (status in ('NEEDS_REVIEW', 'DRAFTED', 'DISMISSED')),
    constraint ck_purchase_inbox_bill_drafted check (status <> 'DRAFTED' or purchase_invoice_id is not null),
    constraint ck_purchase_inbox_bill_lists check (jsonb_typeof(reasons) = 'array' and jsonb_typeof(rate_changes) = 'array'),
    constraint fk_purchase_inbox_bill_party foreign key (party_id, tenant_id) references party (id, tenant_id)
);
create index ix_purchase_inbox_bill_list on purchase_inbox_bill (tenant_id, status, received_at desc, id desc);

alter table purchase_inbox enable row level security;
create policy tenant_isolation on purchase_inbox using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table purchase_inbox_sender enable row level security;
create policy tenant_isolation on purchase_inbox_sender using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table purchase_inbox_bill enable row level security;
create policy tenant_isolation on purchase_inbox_bill using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- An incoming email has no signed-in business yet: this answers only "whose address is this token", nothing else.
create function purchase_inbox_owner(p_token text)
    returns table (tenant_id uuid, run_as uuid)
    language sql
    security definer
    stable
    set search_path = public, pg_temp
as $$
    select i.tenant_id, i.run_as from purchase_inbox i where i.token = p_token
$$;

insert into permission (code, description) values
    ('purchase.inbox.manage', 'See supplier bills received by email and turn them into draft purchases');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.inbox.manage'),
    ('INVENTORY_MANAGER', 'purchase.inbox.manage');
