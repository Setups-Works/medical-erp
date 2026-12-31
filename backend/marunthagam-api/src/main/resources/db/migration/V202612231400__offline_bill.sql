-- SEC-02 (ADR-0016): each counter PC signs its offline bills with its own Ed25519 key; the server keeps the public key
-- and every bill it received, posted or quarantined. A quarantined bill is never dropped silently.
alter table device add column public_key varchar(200), add column key_registered_at timestamptz;

create table offline_bill (
    id            uuid         primary key,          -- the bill's Idempotency-Key, made on the device
    tenant_id     uuid         not null references tenant (id),
    device_id     uuid         not null,             -- no foreign key: an unknown device's bill is kept too
    branch_id     uuid,
    issued_at     timestamptz  not null,
    payload       text         not null check (length(payload) <= 100000),
    signature     varchar(200) not null,
    signature_ok  boolean      not null,
    status        varchar(12)  not null check (status in ('POSTED', 'QUARANTINED', 'DISMISSED')),
    reason_code   varchar(60),
    reason_text   varchar(500),
    invoice_id    uuid,
    doc_no        varchar(40),
    resolution    varchar(300),
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint ck_offline_bill_posted check ((status = 'POSTED') = (invoice_id is not null)),
    constraint ck_offline_bill_reason check (status = 'POSTED' or reason_code is not null)
);
create index ix_offline_bill_tenant_status on offline_bill (tenant_id, status, created_at desc);

alter table offline_bill enable row level security;
create policy tenant_isolation on offline_bill using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
