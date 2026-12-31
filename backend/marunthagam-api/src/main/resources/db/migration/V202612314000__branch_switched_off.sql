-- A branch can be switched off (PLT-03): it keeps its history but takes no new documents and no stock.
alter table branch add column is_active boolean not null default true;
alter table branch add constraint ck_branch_head_office_active check (is_active or not is_head_office);

create function refuse_stock_in_closed_branch() returns trigger language plpgsql as $$
begin
    if exists (select 1 from branch where id = new.branch_id and not is_active) then
        raise exception 'the branch is switched off' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_inventory_movement_open_branch before insert on inventory_movement
    for each row execute function refuse_stock_in_closed_branch();
