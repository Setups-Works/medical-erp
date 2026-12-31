-- taxation: GST rate changes (/gst/rate-changes, GST-15). One bulk, effective-dated change of the GST rate of several
-- HSN codes, kept with its before / after impact report. Applying a change ends each HSN's current hsn_tax row the day
-- before the change date and adds a new open-ended row at the new rate (both in the same transaction as these rows).
--
-- RULES NOT CONFIRMED (R-50 is "CA to confirm"; questions on Hub #1128). The developer chose to build the mechanics
-- now. Builder's rules, Prakalya to confirm:
--   * the change date is today or later (no back-dated change); 1 to 200 HSN codes per change, each once;
--   * the new rate is one of the tenant's tax_rate rows, valid on the change date (never a hard-coded value);
--   * an HSN that already has a row starting on or after the change date, or is already at the new rate, is refused;
--   * a saved change and its lines are never edited or deleted (a later change undoes it);
--   * the impact figures (medicines, stock, open orders) are a snapshot taken when the change was applied.
-- Re-pricing drafts / open orders and MRP relabelling are NOT done here: the report only counts what to check.

create table hsn_rate_change (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    effective_from  date          not null,
    tax_rate_id     uuid          not null,
    -- Snapshot of the new rate as it was applied (the rate row itself is immutable too, this keeps the report readable).
    rate            numeric(7,4)  not null,
    cess            numeric(7,4)  not null,
    hsn_count       integer       not null,
    notes           varchar(200),
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_hsn_rate_change_rate foreign key (tax_rate_id, tenant_id) references tax_rate (id, tenant_id),
    constraint ck_hsn_rate_change_rate check (rate between 0 and 100 and rate = round(rate, 2)),
    constraint ck_hsn_rate_change_cess check (cess between 0 and 100 and cess = round(cess, 2)),
    constraint ck_hsn_rate_change_count check (hsn_count between 1 and 200),
    constraint ck_hsn_rate_change_notes check (notes is null or length(btrim(notes)) between 1 and 200),
    constraint uq_hsn_rate_change_tenant_id unique (id, tenant_id)
);

create table hsn_rate_change_line (
    id                uuid           primary key,
    tenant_id         uuid           not null references tenant (id),
    change_id         uuid           not null,
    hsn               varchar(8)     not null,
    -- The row that was ended (null when the HSN had no rate on the change date).
    old_hsn_tax_id    uuid,
    old_rate          numeric(7,4),
    old_cess          numeric(7,4),
    new_hsn_tax_id    uuid           not null,
    medicine_count    integer        not null,
    batch_count       integer        not null,
    stock_qty         numeric(18,4)  not null,
    stock_value       numeric(18,4)  not null,
    open_order_count  integer        not null,
    created_at        timestamptz    not null,
    created_by        uuid,
    updated_at        timestamptz    not null,
    updated_by        uuid,
    version           bigint         not null default 0,
    constraint fk_hsn_rate_change_line_change foreign key (change_id, tenant_id) references hsn_rate_change (id, tenant_id),
    constraint fk_hsn_rate_change_line_new foreign key (new_hsn_tax_id) references hsn_tax (id),
    constraint fk_hsn_rate_change_line_old foreign key (old_hsn_tax_id) references hsn_tax (id),
    constraint ck_hsn_rate_change_line_hsn check (hsn ~ '^[0-9]{4}([0-9]{2}){0,2}$'),
    constraint ck_hsn_rate_change_line_old check ((old_hsn_tax_id is null) = (old_rate is null)
                                                  and (old_rate is null) = (old_cess is null)),
    constraint ck_hsn_rate_change_line_counts check (medicine_count >= 0 and batch_count >= 0 and open_order_count >= 0
                                                     and stock_qty >= 0 and stock_value >= 0),
    constraint uq_hsn_rate_change_line unique (change_id, hsn)
);

create index ix_hsn_rate_change_tenant on hsn_rate_change (tenant_id, effective_from desc, id desc);
create index ix_hsn_rate_change_line_tenant on hsn_rate_change_line (tenant_id, change_id);
create index ix_hsn_rate_change_line_hsn on hsn_rate_change_line (tenant_id, hsn);

-- A saved change is a record: never edited, never deleted (the service has no such path; this is the backstop).
create function hsn_rate_change_frozen() returns trigger language plpgsql as $$
begin
    raise exception '%: a saved GST rate change is never edited or deleted', tg_table_name
        using errcode = 'check_violation';
end $$;
create trigger trg_hsn_rate_change_frozen before update or delete on hsn_rate_change
    for each row execute function hsn_rate_change_frozen();
create trigger trg_hsn_rate_change_line_frozen before update or delete on hsn_rate_change_line
    for each row execute function hsn_rate_change_frozen();

alter table hsn_rate_change enable row level security;
create policy tenant_isolation on hsn_rate_change using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table hsn_rate_change_line enable row level security;
create policy tenant_isolation on hsn_rate_change_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
