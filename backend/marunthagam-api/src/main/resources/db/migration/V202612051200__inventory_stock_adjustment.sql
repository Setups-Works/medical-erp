-- inventory: Stock adjustment (/inventory/adjustments, INV-07), the first document that writes the stock ledger.
-- A person records what to change and why (status PENDING_APPROVAL, stock untouched); a DIFFERENT person with
-- inventory.adjustment.approve approves it, and only then does the service insert the inventory_movement rows and move
-- stock_balance in one transaction. Approved, rejected and cancelled adjustments are final (a wrong approved one is
-- corrected by a new adjustment, never edited). Lists marked "builder's rule" are not confirmed (Prakalya to confirm).
-- Quantities are numeric(18,4) like the ledger.

-- Why stock changed. Platform-level (no tenant_id, no RLS): the same list for every tenant, read through the API.
-- direction: ANY / DECREASE / INCREASE says which way a line under this reason may move stock (builder's rule: the
-- service refuses a line that goes the other way). The direction values are a closed structural set.
create table stock_adjustment_reason (
    code        varchar(20)  primary key,
    label       varchar(60)  not null,
    direction   varchar(10)  not null default 'ANY',
    is_active   boolean      not null default true,
    sort_order  integer      not null default 0,
    constraint ck_stock_adjustment_reason_code check (code ~ '^[A-Z0-9_]{1,20}$'),
    constraint ck_stock_adjustment_reason_label check (length(btrim(label)) between 1 and 60),
    constraint ck_stock_adjustment_reason_direction check (direction in ('ANY', 'DECREASE', 'INCREASE'))
);
insert into stock_adjustment_reason (code, label, direction, sort_order) values
    ('DAMAGE', 'Damage', 'DECREASE', 1),
    ('THEFT', 'Theft / loss', 'DECREASE', 2),
    ('SAMPLE', 'Sample given', 'DECREASE', 3),
    ('CORRECTION', 'Count correction', 'ANY', 4);

-- The document number comes from a number series of this type (set up per branch and year on /admin/number-series).
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'ADJ', 'Stock adjustment', 10);

create table stock_adjustment (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    doc_no           varchar(40)   not null,
    status           varchar(20)   not null default 'PENDING_APPROVAL',
    reason_code      varchar(20)   not null references stock_adjustment_reason (code),
    note             varchar(200)  not null,
    decided_by       uuid,
    decided_at       timestamptz,
    decision_note    varchar(200),
    -- Replay protection for POST /stock-adjustments: the same key by the same person returns this document.
    idempotency_key  varchar(64),
    request_hash     varchar(64),
    created_at       timestamptz   not null,
    created_by       uuid          not null,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_stock_adjustment_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_stock_adjustment_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint ck_stock_adjustment_status check (status in ('PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'CANCELLED')),
    constraint ck_stock_adjustment_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_stock_adjustment_note check (length(btrim(note)) between 3 and 200 and note !~ '[[:cntrl:]]'),
    constraint ck_stock_adjustment_decision_note check (decision_note is null
        or (length(btrim(decision_note)) between 3 and 200 and decision_note !~ '[[:cntrl:]]')),
    -- Pending has no decision; every other status has who and when.
    constraint ck_stock_adjustment_decided check ((status = 'PENDING_APPROVAL') = (decided_at is null)
        and (decided_at is null) = (decided_by is null)),
    -- Rejecting needs a reason. Maker-checker: approved and rejected by someone other than the creator; only the
    -- creator cancels.
    constraint ck_stock_adjustment_reject_note check (status <> 'REJECTED' or decision_note is not null),
    constraint ck_stock_adjustment_maker_checker check (
        (status in ('APPROVED', 'REJECTED') and decided_by <> created_by)
        or (status = 'CANCELLED' and decided_by = created_by)
        or status = 'PENDING_APPROVAL'),
    constraint ck_stock_adjustment_idempotency check ((idempotency_key is null) = (request_hash is null)
        and (idempotency_key is null or idempotency_key ~ '^[A-Za-z0-9._:-]{8,64}$')),
    constraint uq_stock_adjustment_tenant_id unique (id, tenant_id, branch_id),
    constraint uq_stock_adjustment_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_stock_adjustment_idempotency on stock_adjustment (tenant_id, created_by, idempotency_key)
    where idempotency_key is not null;
create index ix_stock_adjustment_list on stock_adjustment (tenant_id, branch_id, created_at desc, id desc);
create index ix_stock_adjustment_status on stock_adjustment (tenant_id, status, created_at desc);

create table stock_adjustment_line (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    branch_id      uuid          not null,
    adjustment_id  uuid          not null,
    line_no        integer       not null,
    batch_id       uuid          not null,
    -- Snapshot of what the batch was when the line was written: names and batch numbers can be edited later.
    item_id        uuid          not null references item (id),
    item_code      varchar(60),
    item_name      varchar(200)  not null,
    batch_no       varchar(40)   not null,
    -- Signed: negative takes stock out, positive puts it in.
    qty_change     numeric(18,4) not null,
    -- Filled when the adjustment is approved: the balance before and after this line.
    qty_before     numeric(18,4),
    qty_after      numeric(18,4),
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    -- The same branch for the header, every line and its batch.
    constraint fk_stock_adjustment_line_header foreign key (adjustment_id, tenant_id, branch_id)
        references stock_adjustment (id, tenant_id, branch_id),
    constraint fk_stock_adjustment_line_batch foreign key (batch_id, tenant_id, branch_id)
        references batch (id, tenant_id, branch_id),
    constraint ck_stock_adjustment_line_no check (line_no between 1 and 1000),
    constraint ck_stock_adjustment_line_qty check (qty_change <> 0 and abs(qty_change) < 100000000000000),
    constraint ck_stock_adjustment_line_snapshot check (length(btrim(item_name)) >= 1 and length(btrim(batch_no)) >= 1),
    constraint ck_stock_adjustment_line_applied check ((qty_before is null) = (qty_after is null)
        and (qty_before is null or (qty_before >= 0 and qty_after >= 0 and qty_after = qty_before + qty_change))),
    constraint uq_stock_adjustment_line_no unique (adjustment_id, line_no),
    -- One line per batch: two lines for the same batch would hide a mistake.
    constraint uq_stock_adjustment_line_batch unique (adjustment_id, batch_id)
);
create index ix_stock_adjustment_line_adjustment on stock_adjustment_line (tenant_id, adjustment_id, line_no);
create index ix_stock_adjustment_line_batch on stock_adjustment_line (tenant_id, batch_id);

-- A decided adjustment is final; nothing is ever deleted. Only what the approval itself fills in may change a pending one.
create function stock_adjustment_guard() returns trigger language plpgsql as $$
begin
    if tg_op = 'DELETE' then
        raise exception 'a stock adjustment is never deleted: cancel it or adjust again' using errcode = 'check_violation';
    end if;
    if old.status <> 'PENDING_APPROVAL' then
        raise exception 'a decided stock adjustment is final: adjust again instead' using errcode = 'check_violation';
    end if;
    if new.id <> old.id or new.tenant_id <> old.tenant_id or new.branch_id <> old.branch_id
       or new.doc_no <> old.doc_no or new.reason_code <> old.reason_code or new.note <> old.note
       or new.created_by <> old.created_by or new.created_at <> old.created_at then
        raise exception 'what a stock adjustment says cannot be edited' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_stock_adjustment_guard before update or delete on stock_adjustment
    for each row execute function stock_adjustment_guard();

create function stock_adjustment_line_guard() returns trigger language plpgsql as $$
declare
    parent_status varchar(20);
begin
    if tg_op = 'DELETE' then
        raise exception 'a stock adjustment line is never deleted' using errcode = 'check_violation';
    end if;
    select status into parent_status from stock_adjustment where id = old.adjustment_id and tenant_id = old.tenant_id;
    if parent_status is distinct from 'PENDING_APPROVAL' then
        raise exception 'a decided stock adjustment is final: adjust again instead' using errcode = 'check_violation';
    end if;
    if new.batch_id <> old.batch_id or new.qty_change <> old.qty_change or new.adjustment_id <> old.adjustment_id then
        raise exception 'what a stock adjustment line says cannot be edited' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_stock_adjustment_line_guard before update or delete on stock_adjustment_line
    for each row execute function stock_adjustment_line_guard();

alter table stock_adjustment enable row level security;
create policy tenant_isolation on stock_adjustment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table stock_adjustment_line enable row level security;
create policy tenant_isolation on stock_adjustment_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
