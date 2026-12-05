-- inventory: stock reconciliation runs (/inventory/reconciliation, INV-12, DATA_MODEL.md "Ledger = balance"). A run
-- compares, per batch, stock_balance.qty with the sum of inventory_movement.qty_change and records only the COUNTS;
-- which batches drift is always computed live from the two ledger tables, so there is no copy to go stale.
-- Runs are history: insert-only (a trigger rejects UPDATE and DELETE), like the ledger they check. The nightly job
-- writes SCHEDULED runs (requested_by null); a person writes MANUAL ones (requested_by set).
-- "trigger_kind" because TRIGGER is an SQL keyword. Actual vs counted stock needs the stock count (INV-09), not built.

create table stock_reconciliation_run (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    trigger_kind     varchar(10)  not null,
    status           varchar(10)  not null,
    batches_checked  integer      not null,
    drift_count      integer      not null,
    started_at       timestamptz  not null,
    finished_at      timestamptz  not null,
    requested_by     uuid,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null default 0,
    constraint ck_stock_reconciliation_run_trigger check (trigger_kind in ('MANUAL', 'SCHEDULED')),
    constraint ck_stock_reconciliation_run_status check (status in ('CLEAN', 'DRIFT')),
    constraint ck_stock_reconciliation_run_counts check (batches_checked >= 0 and drift_count >= 0
        and drift_count <= batches_checked),
    constraint ck_stock_reconciliation_run_status_counts check ((status = 'CLEAN') = (drift_count = 0)),
    constraint ck_stock_reconciliation_run_times check (finished_at >= started_at),
    constraint ck_stock_reconciliation_run_requester check ((trigger_kind = 'MANUAL') = (requested_by is not null))
);
create index ix_stock_reconciliation_run_tenant_started on stock_reconciliation_run (tenant_id, started_at desc);

create function stock_reconciliation_run_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'stock_reconciliation_run is insert-only: start a new run instead' using errcode = 'check_violation';
end $$;
create trigger trg_stock_reconciliation_run_no_change before update or delete on stock_reconciliation_run
    for each row execute function stock_reconciliation_run_insert_only();

alter table stock_reconciliation_run enable row level security;
create policy tenant_isolation on stock_reconciliation_run using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
