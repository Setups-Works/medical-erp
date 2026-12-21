-- purchase: chain indents (PUR-20, /purchase/indents) and the branch-to-branch stock transfer they need (inventory).
--
-- An outlet (branch) raises an indent for medicines it needs, by hand or from its min / max levels. Head office either puts
-- the lines of several indents on one supplier purchase order, or sends them from a warehouse branch by stock transfer, or
-- declines a line with a reason. A transfer takes stock out of the sending branch at dispatch (TRANSFER_OUT, batch by batch,
-- earliest expiry first) and puts it into the receiving branch when the receiver confirms (TRANSFER_IN, same batch
-- identity); until then it is in transit. Stock moves only through inventory_movement rows (AGENTS.md rule 4).
-- Indent status (mine): DRAFT, SUBMITTED (waiting for head office), PARTIAL (some lines handled), FULFILLED (every line handled,
-- at least one ordered or sent), CLOSED (every line declined), CANCELLED (the outlet withdrew it before head office acted).
-- Rules marked "mine" are the builder's; see RESEARCHED_ANSWERS.md.

insert into lookup_option (list_code, code, label, sort_order) values
    ('document_type', 'IND', 'Indent', 30),
    ('document_type', 'STF', 'Stock transfer', 31);

-- ---------- stock transfer ----------
create table stock_transfer (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    from_branch_id   uuid         not null references branch (id),
    to_branch_id     uuid         not null references branch (id),
    fy_id            uuid         not null references financial_year (id),
    doc_no           varchar(40)  not null,
    doc_date         date         not null,
    status           varchar(12)  not null default 'IN_TRANSIT',
    notes            varchar(300),
    indent_id        uuid,
    dispatched_at    timestamptz  not null,
    dispatched_by    uuid,
    received_at      timestamptz,
    received_by      uuid,
    cancelled_at     timestamptz,
    cancelled_by     uuid,
    cancel_reason    varchar(200),
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null default 0,
    constraint uq_stock_transfer_id_tenant unique (id, tenant_id),
    constraint uq_stock_transfer_no unique (tenant_id, from_branch_id, fy_id, doc_no),
    constraint ck_stock_transfer_status check (status in ('IN_TRANSIT', 'RECEIVED', 'CANCELLED')),
    constraint ck_stock_transfer_branches check (from_branch_id <> to_branch_id),
    constraint ck_stock_transfer_notes check (notes is null or (char_length(notes) between 1 and 300
        and notes = btrim(notes) and notes !~ '[[:cntrl:]]')),
    constraint ck_stock_transfer_received check ((status = 'RECEIVED') = (received_at is not null)),
    constraint ck_stock_transfer_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)
        and (status = 'CANCELLED') = (cancel_reason is not null))
);
create index ix_stock_transfer_to on stock_transfer (tenant_id, to_branch_id, status, doc_date desc);
create index ix_stock_transfer_from on stock_transfer (tenant_id, from_branch_id, doc_date desc);
create index ix_stock_transfer_indent on stock_transfer (tenant_id, indent_id) where indent_id is not null;

create table stock_transfer_line (
    id                 uuid          primary key,
    tenant_id          uuid          not null references tenant (id),
    transfer_id        uuid          not null,
    line_no            integer       not null,
    item_id            uuid          not null,
    batch_id           uuid          not null,
    batch_no           varchar(40)   not null,
    expiry_date        date          not null,
    mrp                numeric(18,4) not null,
    ptr                numeric(18,4),
    pts                numeric(18,4),
    selling_rate       numeric(18,4),
    purchase_rate      numeric(18,4) not null,
    landed_cost        numeric(18,4) not null,
    qty                numeric(18,4) not null,
    received_batch_id  uuid,
    created_at         timestamptz   not null,
    created_by         uuid,
    constraint fk_stock_transfer_line foreign key (transfer_id, tenant_id) references stock_transfer (id, tenant_id),
    constraint uq_stock_transfer_line_no unique (transfer_id, line_no),
    constraint ck_stock_transfer_line_qty check (qty > 0)
);
create index ix_stock_transfer_line_item on stock_transfer_line (tenant_id, item_id);

alter table stock_transfer enable row level security;
create policy tenant_isolation on stock_transfer using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table stock_transfer_line enable row level security;
create policy tenant_isolation on stock_transfer_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- indent ----------
create table indent (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    branch_id     uuid         not null references branch (id),
    fy_id         uuid         not null references financial_year (id),
    doc_no        varchar(40)  not null,
    doc_date      date         not null,
    needed_by     date,
    source        varchar(10)  not null,
    status        varchar(12)  not null default 'DRAFT',
    notes         varchar(300),
    idempotency_key uuid,
    submitted_at  timestamptz,
    submitted_by  uuid,
    cancelled_at  timestamptz,
    cancelled_by  uuid,
    cancel_reason varchar(200),
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint uq_indent_id_tenant unique (id, tenant_id),
    constraint uq_indent_no unique (tenant_id, branch_id, fy_id, doc_no),
    constraint ck_indent_source check (source in ('MANUAL', 'MIN_MAX')),
    constraint ck_indent_status check (status in ('DRAFT', 'SUBMITTED', 'PARTIAL', 'FULFILLED', 'CLOSED', 'CANCELLED')),
    constraint ck_indent_needed_by check (needed_by is null or needed_by >= doc_date),
    constraint ck_indent_notes check (notes is null or (char_length(notes) between 1 and 300
        and notes = btrim(notes) and notes !~ '[[:cntrl:]]')),
    constraint ck_indent_submitted check ((status = 'DRAFT' or status = 'CANCELLED') or submitted_at is not null),
    constraint ck_indent_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)
        and (status = 'CANCELLED') = (cancel_reason is not null))
);
create unique index ux_indent_idempotency on indent (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_indent_branch on indent (tenant_id, branch_id, status, doc_date desc);

create table indent_line (
    id                 uuid          primary key,
    tenant_id          uuid          not null references tenant (id),
    indent_id          uuid          not null,
    line_no            integer       not null,
    item_id            uuid          not null references item (id),
    qty                numeric(18,4) not null,
    -- Null while open; then how head office handled the line.
    fulfilment         varchar(10),
    qty_fulfilled      numeric(18,4),
    purchase_order_id  uuid          references purchase_order (id),
    stock_transfer_id  uuid          references stock_transfer (id),
    declined_reason    varchar(200),
    handled_at         timestamptz,
    handled_by         uuid,
    created_at         timestamptz   not null,
    created_by         uuid,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    constraint fk_indent_line foreign key (indent_id, tenant_id) references indent (id, tenant_id),
    constraint uq_indent_line_no unique (indent_id, line_no),
    constraint uq_indent_line_item unique (indent_id, item_id),
    constraint ck_indent_line_qty check (qty > 0),
    constraint ck_indent_line_fulfilment check (fulfilment is null or fulfilment in ('PURCHASE', 'TRANSFER', 'DECLINED')),
    constraint ck_indent_line_handled check ((fulfilment is null) = (handled_at is null)),
    constraint ck_indent_line_qty_fulfilled check ((fulfilment in ('PURCHASE', 'TRANSFER')) = (qty_fulfilled is not null)
        and (qty_fulfilled is null or qty_fulfilled > 0)),
    constraint ck_indent_line_links check ((fulfilment = 'PURCHASE') = (purchase_order_id is not null)
        and (fulfilment = 'TRANSFER') = (stock_transfer_id is not null)),
    constraint ck_indent_line_declined check ((fulfilment = 'DECLINED') = (declined_reason is not null))
);
create index ix_indent_line_open on indent_line (tenant_id, item_id) where fulfilment is null;

alter table indent enable row level security;
create policy tenant_isolation on indent using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table indent_line enable row level security;
create policy tenant_isolation on indent_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

alter table stock_transfer add constraint fk_stock_transfer_indent foreign key (indent_id, tenant_id) references indent (id, tenant_id);

-- ---------- permissions (PAGES.md: Indents is for OW BM IM) ----------
insert into permission (code, description) values
    ('purchase.indent.view', 'See indents and how far each outlet''s request has got'),
    ('purchase.indent.manage', 'Raise, change, submit and cancel an outlet''s indent'),
    ('purchase.indent.consolidate', 'Head office: put indent lines on a purchase order, send them from a warehouse or decline them'),
    ('inventory.transfer.view', 'See stock transfers between branches'),
    ('inventory.transfer.manage', 'Send stock to another branch, receive a transfer or cancel one in transit');
-- Outlet staff (the branch manager) raise and follow indents and work with transfers; head office (the owner and the inventory
-- manager) also consolidates. A holder of the consolidate permission sees every outlet's indents.
insert into role_permission (role, permission_code)
select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role),
       (values ('purchase.indent.view'), ('purchase.indent.manage'), ('inventory.transfer.view'), ('inventory.transfer.manage')) as p(code);
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.indent.consolidate'),
    ('INVENTORY_MANAGER', 'purchase.indent.consolidate');
