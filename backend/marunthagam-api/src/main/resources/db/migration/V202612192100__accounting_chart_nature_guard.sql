-- accounting: a ledger and a sub-group always have the nature of the group they sit under (CHART_OF_ACCOUNTS.md rule 2),
-- also for the groups and ledgers a business adds itself (ACX-03).
create function check_account_nature() returns trigger language plpgsql as $$
declare parent_nature text;
begin
    if tg_table_name = 'ledger_group' then
        if new.parent_id is null then
            return new;
        end if;
        select nature into parent_nature from ledger_group where id = new.parent_id and tenant_id = new.tenant_id;
        if parent_nature is distinct from new.nature then
            raise exception 'a sub-group has the nature of its group' using errcode = 'check_violation';
        end if;
    else
        if new.group_id is null then
            return new;
        end if;
        select nature into parent_nature from ledger_group where id = new.group_id and tenant_id = new.tenant_id;
        if parent_nature is distinct from new.kind then
            raise exception 'a ledger has the nature of its group' using errcode = 'check_violation';
        end if;
    end if;
    return new;
end $$;
create trigger trg_ledger_group_nature before insert or update of parent_id, nature on ledger_group
    for each row execute function check_account_nature();
create trigger trg_ledger_account_nature before insert or update of group_id, kind on ledger_account
    for each row execute function check_account_nature();
