-- Dispatch checking (WHS-19): a checker scans every medicine and batch of a packed delivery challan before it leaves, and
-- the system compares the scans with the challan lines. One check per challan; several people may scan into it in
-- parallel, each scan remembers who made it, and the checkers' names go on the packing slip. A scan is a fact (never
-- edited: a wrong one is removed by the person who made it while the check is open). A check can be completed only when
-- every line matches; a challan is not dispatched on a mismatch.

create table dispatch_check (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null,
    challan_id      uuid          not null,
    status          varchar(10)   not null default 'OPEN',
    started_at      timestamptz   not null,
    completed_at    timestamptz,
    completed_by    uuid,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_dispatch_check_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_dispatch_check_challan foreign key (challan_id, tenant_id) references delivery_challan (id, tenant_id),
    constraint ck_dispatch_check_status check (status in ('OPEN', 'COMPLETED')),
    constraint ck_dispatch_check_completed check ((status = 'COMPLETED') = (completed_at is not null)
        and (status = 'COMPLETED') = (completed_by is not null)),
    constraint uq_dispatch_check_tenant_id unique (id, tenant_id),
    constraint uq_dispatch_check_challan unique (tenant_id, challan_id)
);
create index ix_dispatch_check_list on dispatch_check (tenant_id, status, started_at desc);

create table dispatch_check_scan (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    check_id        uuid          not null,
    item_id         uuid          not null references item (id),
    batch_no        varchar(40)   not null,
    qty             numeric(14,3) not null,
    scanned_by      uuid          not null,
    scanned_at      timestamptz   not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_dispatch_check_scan_check foreign key (check_id, tenant_id) references dispatch_check (id, tenant_id),
    constraint ck_dispatch_check_scan_batch check (length(btrim(batch_no)) between 1 and 40),
    constraint ck_dispatch_check_scan_qty check (qty > 0 and qty < 100000)
);
create index ix_dispatch_check_scan_check on dispatch_check_scan (tenant_id, check_id, item_id);

alter table dispatch_check enable row level security;
create policy tenant_isolation on dispatch_check using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table dispatch_check_scan enable row level security;
create policy tenant_isolation on dispatch_check_scan using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.dispatch-check.view', 'See dispatch checks and their mismatches'),
    ('sales.dispatch-check.manage', 'Scan, remove scans and complete a dispatch check');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.dispatch-check.view'),
    ('OWNER', 'sales.dispatch-check.manage'),
    ('BRANCH_MANAGER', 'sales.dispatch-check.view'),
    ('BRANCH_MANAGER', 'sales.dispatch-check.manage'),
    ('INVENTORY_MANAGER', 'sales.dispatch-check.view'),
    ('INVENTORY_MANAGER', 'sales.dispatch-check.manage');
