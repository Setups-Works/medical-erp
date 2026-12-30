-- Stock valuation method (INV-10, CALCULATIONS.md section 11): each batch at its own cost (as until now, still the default),
-- weighted average per medicine and branch, or first in first out. Worked out from the ledger every time, never stored, so
-- the valuation report, the final accounts and the year closing always agree.
insert into lookup_option (list_code, code, label, sort_order) values
    ('stock_valuation_method', 'BATCH_COST', 'Each batch at its own cost', 1),
    ('stock_valuation_method', 'WEIGHTED_AVERAGE', 'Weighted average', 2),
    ('stock_valuation_method', 'FIFO', 'First in, first out (FIFO)', 3);
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code, pattern) values
    ('stock.valuation_method', 'LIST', 'stock_valuation_method', 'BATCH_COST', null, null, 13,
     'How stock is valued', 'Used by Stock valuation, the final accounts and the year closing. A change also changes the value shown for past dates, so change it only at the start of a financial year and ask your accountant first.', 'STOCK', null);

create function stock_valuation_method(p_tenant uuid) returns text language sql stable as $$
    select coalesce((select value from tenant_setting where tenant_id = p_tenant and key = 'stock.valuation_method'),
                    (select default_value from setting_definition where key = 'stock.valuation_method'))
$$;

-- Running weighted average: state = {quantity, average}. Goods coming in at a cost move the average (4 decimals, as
-- Valuation.weightedAverage does); everything else, customer returns included, moves only the quantity.
create function stock_average_step(s numeric[], p_qty numeric, p_cost numeric, p_sets_cost boolean) returns numeric[]
    language sql immutable as $$
    select case when p_sets_cost or s[2] is null
                then array[s[1] + p_qty,
                           case when s[1] <= 0 or s[2] is null then p_cost
                                else round((s[1] * s[2] + p_qty * p_cost) / (s[1] + p_qty), 4) end]
                else array[s[1] + p_qty, s[2]] end
$$;
create aggregate stock_average(numeric, numeric, boolean) (
    sfunc = stock_average_step, stype = numeric[], initcond = '{0,null}');

-- What one unit of each batch is worth before p_end. A batch with no known cost has none (and is left out of the averages).
-- Runs as the caller, so row level security applies.
create function stock_unit_cost(p_tenant uuid, p_end timestamptz) returns table (batch_id uuid, unit_cost numeric)
    language plpgsql stable as $$
declare
    v_method text := stock_valuation_method(p_tenant);
begin
    if v_method = 'BATCH_COST' then
        return query select b.id, coalesce(b.landed_cost, b.purchase_rate) from batch b where b.tenant_id = p_tenant;
        return;
    end if;
    return query
    with mv as (
        select b.branch_id, b.item_id, m.qty_change as qty, coalesce(b.landed_cost, b.purchase_rate) as cost, m.occurred_at, m.id,
               m.qty_change > 0 and m.movement_type not in ('SALE', 'SALES_RETURN', 'PURCHASE_RETURN', 'EXPIRY_RETURN') as sets_cost
          from inventory_movement m
          join batch b on b.tenant_id = m.tenant_id and b.id = m.batch_id
         where m.tenant_id = p_tenant and m.occurred_at < p_end
           and coalesce(b.landed_cost, b.purchase_rate) is not null
           -- A move between two shelves or stores of one branch is not goods coming in.
           and m.source_type is distinct from 'LOCATION_MOVE'),
    averaged as (
        select mv.branch_id, mv.item_id, (stock_average(mv.qty, mv.cost, mv.sets_cost order by mv.occurred_at, mv.id))[2] as unit
          from mv where v_method = 'WEIGHTED_AVERAGE' group by mv.branch_id, mv.item_id),
    held as (
        select mv.branch_id, mv.item_id, sum(mv.qty) as qty from mv where v_method = 'FIFO' group by mv.branch_id, mv.item_id),
    -- First in, first out: what is left is the newest of what came in.
    layer as (
        select mv.branch_id, mv.item_id, mv.cost, mv.occurred_at, mv.id, mv.qty as came_in,
               sum(mv.qty) over (partition by mv.branch_id, mv.item_id order by mv.occurred_at desc, mv.id desc) as so_far
          from mv where v_method = 'FIFO' and mv.sets_cost),
    taken as (
        select l.branch_id, l.item_id, sum(x.qty) as qty, sum(x.qty * l.cost) as value,
               (array_agg(l.cost order by l.occurred_at, l.id))[1] as oldest,
               (array_agg(l.cost order by l.occurred_at desc, l.id desc))[1] as newest
          from layer l
          join held h on h.branch_id = l.branch_id and h.item_id = l.item_id
          cross join lateral (select greatest(least(l.came_in, h.qty - (l.so_far - l.came_in)), 0) as qty) x
         group by l.branch_id, l.item_id),
    unit_costs as (
        select a.branch_id, a.item_id, a.unit from averaged a
        union all
        select h.branch_id, h.item_id,
               case when h.qty > 0 then (t.value + (h.qty - t.qty) * t.oldest) / h.qty else t.newest end
          from held h join taken t on t.branch_id = h.branch_id and t.item_id = h.item_id)
    select b.id, case when coalesce(b.landed_cost, b.purchase_rate) is not null
                      then coalesce(u.unit, b.landed_cost, b.purchase_rate) end
      from batch b
      left join unit_costs u on u.branch_id = b.branch_id and u.item_id = b.item_id
     where b.tenant_id = p_tenant;
end $$;
