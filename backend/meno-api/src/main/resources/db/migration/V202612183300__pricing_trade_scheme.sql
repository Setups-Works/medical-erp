-- pricing: trade schemes (PRC-05 scheme discount %, PRC-10 value-based schemes, WHS-08 retailer / item overrides),
-- page /wholesale/schemes. One row is one scheme:
--   ITEM_PERCENT     a scheme discount % on one medicine's line;
--   VALUE_PERCENT    spend at least min_spend (on one medicine, or on the whole bill) and get discount_pct;
--   VALUE_FREE_GOODS spend at least min_spend and get free_qty of free_item_id (once per bill).
-- party_id set = a retailer-wise scheme, which overrides the general one (WHS-08); item_id set = item-wise.
-- Invoices don't read it yet (wholesale billing is not built); /api/v1/trade-schemes/evaluate answers what would apply.
-- Builder's rules, Prakalya to confirm: percentages above 0 up to 100 with 2 decimals; amounts above 0 with 2
-- decimals; no two ACTIVE schemes of one kind, medicine, retailer and spend threshold overlap in dates (different
-- thresholds are slabs: the highest one reached wins). This is separate from free_qty_scheme (PRC-04).

create table trade_scheme (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    name          varchar(80)   not null,
    kind          varchar(20)   not null,
    item_id       uuid          references item (id),
    party_id      uuid          references party (id),
    min_spend     numeric(18,4),
    discount_pct  numeric(5,2),
    free_item_id  uuid          references item (id),
    free_qty      numeric(14,3),
    valid_from    date          not null,
    valid_to      date,
    active        boolean       not null default true,
    notes         varchar(200),
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint ck_trade_scheme_kind check (kind in ('ITEM_PERCENT', 'VALUE_PERCENT', 'VALUE_FREE_GOODS')),
    constraint ck_trade_scheme_name check (length(btrim(name)) between 1 and 80),
    constraint ck_trade_scheme_pct check (discount_pct is null or (discount_pct > 0 and discount_pct <= 100)),
    constraint ck_trade_scheme_spend check (min_spend is null or (min_spend > 0 and min_spend < 10000000000)),
    constraint ck_trade_scheme_free_qty check (free_qty is null or (free_qty > 0 and free_qty < 100000)),
    constraint ck_trade_scheme_dates check (valid_to is null or valid_to >= valid_from),
    constraint ck_trade_scheme_notes check (notes is null or length(btrim(notes)) between 1 and 200),
    -- Which columns each kind needs, and which it must leave empty.
    constraint ck_trade_scheme_shape check (
        (kind = 'ITEM_PERCENT' and item_id is not null and discount_pct is not null and min_spend is null
            and free_item_id is null and free_qty is null)
     or (kind = 'VALUE_PERCENT' and discount_pct is not null and min_spend is not null
            and free_item_id is null and free_qty is null)
     or (kind = 'VALUE_FREE_GOODS' and discount_pct is null and min_spend is not null
            and free_item_id is not null and free_qty is not null))
);
create index ix_trade_scheme_item on trade_scheme (tenant_id, item_id, valid_from);
create index ix_trade_scheme_party on trade_scheme (tenant_id, party_id, valid_from);

alter table trade_scheme enable row level security;
create policy tenant_isolation on trade_scheme using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- No overlap between active schemes with the same scope (kind, medicine, retailer, threshold); same locking idea as
-- free_qty_scheme_no_overlap (V202612041600): a per-scope advisory lock serialises two saves at the same moment.
create function trade_scheme_no_overlap() returns trigger language plpgsql as $$
declare
    nil constant uuid := '00000000-0000-0000-0000-000000000000';
begin
    if not new.active then
        return new;
    end if;
    perform pg_advisory_xact_lock(hashtextextended('trade_scheme:' || new.tenant_id::text || ':' || new.kind || ':'
        || coalesce(new.item_id, nil)::text || ':' || coalesce(new.party_id, nil)::text, 0));
    if exists (
        select 1 from trade_scheme s
         where s.tenant_id = new.tenant_id and s.id <> new.id and s.active and s.kind = new.kind
           and coalesce(s.item_id, nil) = coalesce(new.item_id, nil)
           and coalesce(s.party_id, nil) = coalesce(new.party_id, nil)
           and coalesce(s.min_spend, -1) = coalesce(new.min_spend, -1)
           and s.valid_from <= coalesce(new.valid_to, 'infinity'::date)
           and new.valid_from <= coalesce(s.valid_to, 'infinity'::date)) then
        raise exception 'trade_scheme overlaps another active scheme with the same scope'
            using errcode = 'exclusion_violation', constraint = 'ex_trade_scheme_overlap';
    end if;
    return new;
end $$;
create trigger trg_trade_scheme_no_overlap before insert or update on trade_scheme
    for each row execute function trade_scheme_no_overlap();
