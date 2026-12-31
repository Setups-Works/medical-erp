-- purchase: a draft purchase order can now be changed (PUT /api/v1/purchase-orders/{id}), which replaces its lines. The
-- database keeps the rule the service checks: once an order has left DRAFT its lines are never changed or removed.

create function purchase_order_line_draft_only() returns trigger language plpgsql as $$
begin
    if exists (select 1 from purchase_order o where o.id = old.order_id and o.status <> 'DRAFT') then
        raise exception 'the lines of a purchase order that is not a draft are fixed' using errcode = 'check_violation';
    end if;
    if tg_op = 'DELETE' then
        return old;
    end if;
    return new;
end $$;

create trigger trg_purchase_order_line_draft_only before update or delete on purchase_order_line
    for each row execute function purchase_order_line_draft_only();
