-- trade: retailers who are not on MENO order from a distributor in the browser (WHS-10, /portal).
-- An access belongs to the distributor and is one of its customers. It signs in with a shop code and a password the
-- retailer chose through a one-time link; it is not an app_user and holds no permission. Only hashes are kept.
create table portal_access (
    id                 uuid         primary key,
    tenant_id          uuid         not null references tenant (id),
    customer_id        uuid         not null,
    branch_id          uuid         not null,
    shop_code          varchar(14)  not null,
    show_stock_qty     boolean      not null default true,
    status             varchar(10)  not null default 'INVITED',
    password_hash      varchar(200),
    link_hash          varchar(64),
    link_expires_at    timestamptz,
    failed_attempts    integer      not null default 0,
    locked_until       timestamptz,
    activated_at       timestamptz,
    last_sign_in_at    timestamptz,
    ended_at           timestamptz,
    created_at         timestamptz  not null,
    created_by         uuid,
    updated_at         timestamptz  not null,
    updated_by         uuid,
    version            bigint       not null default 0,
    constraint fk_portal_access_customer foreign key (customer_id, tenant_id) references party (id, tenant_id),
    constraint fk_portal_access_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint uq_portal_access_tenant unique (id, tenant_id),
    constraint uq_portal_access_code unique (shop_code),
    constraint ck_portal_access_code check (shop_code ~ '^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$'),
    constraint ck_portal_access_status check (status in ('INVITED', 'ACTIVE', 'ENDED')),
    constraint ck_portal_access_active check ((status <> 'ACTIVE' or password_hash is not null)
        and (password_hash is null or activated_at is not null)),
    constraint ck_portal_access_link check ((link_hash is null) = (link_expires_at is null)),
    constraint ck_portal_access_ended check ((status = 'ENDED') = (ended_at is not null)
        and (status <> 'ENDED' or (link_hash is null and password_hash is null))),
    constraint ck_portal_access_attempts check (failed_attempts >= 0)
);
create unique index ux_portal_access_link on portal_access (link_hash) where link_hash is not null;
create unique index ux_portal_access_customer on portal_access (tenant_id, customer_id) where status <> 'ENDED';
create index ix_portal_access_tenant on portal_access (tenant_id, created_at desc);

create table portal_session (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenant (id),
    access_id   uuid        not null,
    token_hash  varchar(64) not null,
    created_at  timestamptz not null,
    expires_at  timestamptz not null,
    constraint fk_portal_session_access foreign key (access_id, tenant_id) references portal_access (id, tenant_id),
    constraint uq_portal_session_token unique (token_hash),
    constraint ck_portal_session_time check (expires_at > created_at)
);
create index ix_portal_session_access on portal_session (tenant_id, access_id);

alter table portal_access enable row level security;
create policy tenant_isolation on portal_access using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table portal_session enable row level security;
create policy tenant_isolation on portal_session using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into lookup_option (list_code, code, label, sort_order) values ('order_source', 'PORTAL', 'Retailer portal', 6);
