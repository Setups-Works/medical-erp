-- GRN check-in (WHS-19, second half): the same scan as dispatch checking, but for goods coming in. A checker scans every
-- medicine and batch of a goods received note against its lines and says which rack each pack goes on. One check per
-- GRN; several people scan into it in parallel and each scan keeps who made it. A scan is a fact (a wrong one is removed
-- while the check is open). A check is completed only when every line matches; completing it records where the goods
-- were put, it does not post stock (a GRN is still a record only, see GoodsReceiptStatus).

-- A rack must belong to the branch of the check: the composite foreign keys below need this key.
alter table rack add constraint uq_rack_tenant_branch_id unique (id, tenant_id, branch_id);

create table grn_check (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null,
    receipt_id      uuid          not null,
    status          varchar(10)   not null default 'OPEN',
    started_at      timestamptz   not null,
    completed_at    timestamptz,
    completed_by    uuid,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_grn_check_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_grn_check_receipt foreign key (receipt_id, tenant_id) references goods_receipt (id, tenant_id),
    constraint ck_grn_check_status check (status in ('OPEN', 'COMPLETED')),
    constraint ck_grn_check_completed check ((status = 'COMPLETED') = (completed_at is not null)
        and (status = 'COMPLETED') = (completed_by is not null)),
    constraint uq_grn_check_tenant_id unique (id, tenant_id),
    constraint uq_grn_check_tenant_branch_id unique (id, tenant_id, branch_id),
    constraint uq_grn_check_receipt unique (tenant_id, receipt_id)
);
create index ix_grn_check_list on grn_check (tenant_id, status, started_at desc);

create table grn_check_scan (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null,
    check_id        uuid          not null,
    item_id         uuid          not null references item (id),
    batch_no        varchar(30)   not null,
    qty             numeric(14,3) not null,
    rack_id         uuid          not null,
    scanned_by      uuid          not null,
    scanned_at      timestamptz   not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_grn_check_scan_check foreign key (check_id, tenant_id, branch_id)
        references grn_check (id, tenant_id, branch_id),
    constraint fk_grn_check_scan_rack foreign key (rack_id, tenant_id, branch_id)
        references rack (id, tenant_id, branch_id),
    constraint ck_grn_check_scan_batch check (length(btrim(batch_no)) between 1 and 30),
    constraint ck_grn_check_scan_qty check (qty > 0 and qty < 100000)
);
create index ix_grn_check_scan_check on grn_check_scan (tenant_id, check_id, item_id);

alter table grn_check enable row level security;
create policy tenant_isolation on grn_check using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table grn_check_scan enable row level security;
create policy tenant_isolation on grn_check_scan using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('purchase.grn-check.view', 'See GRN check-ins, their mismatches and the racks chosen'),
    ('purchase.grn-check.manage', 'Scan, remove scans and complete a GRN check-in');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.grn-check.view'),
    ('OWNER', 'purchase.grn-check.manage'),
    ('BRANCH_MANAGER', 'purchase.grn-check.view'),
    ('BRANCH_MANAGER', 'purchase.grn-check.manage'),
    ('INVENTORY_MANAGER', 'purchase.grn-check.view'),
    ('INVENTORY_MANAGER', 'purchase.grn-check.manage');
