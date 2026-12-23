-- CRM-04: points earned and redeemed. Rows are only ever added.
create table loyalty_entry (
    id           uuid          primary key,
    tenant_id    uuid          not null references tenant (id),
    party_id     uuid          not null references party (id),
    entry_type   varchar(6)    not null,
    points       integer       not null,
    value_amount numeric(18,4),
    invoice_id   uuid,
    note         varchar(200),
    created_at   timestamptz   not null,
    created_by   uuid,
    updated_at   timestamptz   not null,
    updated_by   uuid,
    version      bigint        not null default 0,
    constraint ck_loyalty_entry_type check (entry_type in ('EARN', 'REDEEM', 'ADJUST')),
    constraint ck_loyalty_entry_points check (points <> 0 and (entry_type <> 'EARN' or points > 0)
        and (entry_type <> 'REDEEM' or points < 0))
);
create unique index ux_loyalty_entry_invoice on loyalty_entry (tenant_id, invoice_id) where entry_type = 'EARN';
create index ix_loyalty_entry_party on loyalty_entry (tenant_id, party_id, created_at desc);
alter table loyalty_entry enable row level security;
create policy tenant_isolation on loyalty_entry using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
