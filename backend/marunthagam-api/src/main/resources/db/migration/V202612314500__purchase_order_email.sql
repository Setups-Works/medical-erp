-- Purchase orders sent by email (PUR-01): one row per attempt, never changed. SENT means the mail server took it, not
-- that the supplier read it.
create table purchase_order_email (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    order_id   uuid         not null,
    sent_to    varchar(254) not null,
    status     varchar(10)  not null,
    sent_at    timestamptz  not null,
    sent_by    uuid,
    constraint fk_po_email_order foreign key (order_id, tenant_id) references purchase_order (id, tenant_id),
    constraint ck_po_email_status check (status in ('SENT', 'FAILED'))
);
create index ix_po_email_order on purchase_order_email (tenant_id, order_id, sent_at desc);
alter table purchase_order_email enable row level security;
create policy tenant_isolation on purchase_order_email using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
