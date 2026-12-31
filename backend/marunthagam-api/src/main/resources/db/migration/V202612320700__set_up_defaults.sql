-- tenancy + sales: number series and payment modes to start with, so a business that forgot to set them up can still
-- bill, buy and take money. They are ordinary rows: the owner edits them on Number series and Document masters.
-- The two functions are called by the app when a branch, a firm or the books are saved, and once below for every business
-- that exists today. They only add what is missing, never change a row, and run under the caller's row-level security.

-- 1. Number series: one per branch, open financial year and document type.
--    Prefix: the type's code when it is short, else its initials (SUPPLIER_CLAIM -> SC), at most 4 characters; a prefix
--    already used in that year gets a number (INV, INV2, INV3), because two series may not share one (Rule 46).
--    Digits: 5, so the longest number is 4 + 1 + 5 + 1 + 5 = 16 characters. A type the owner switched off stays off.
create function add_default_number_series(p_tenant uuid, p_by uuid, p_at timestamptz) returns integer
    language plpgsql as $$
declare
    r record;
    v_base text;
    v_prefix text;
    n integer;
    v_rows integer;
    v_added integer := 0;
begin
    for r in
        select b.id as branch_id, y.id as fy_id, t.code
          from branch b
          join financial_year y on y.tenant_id = b.tenant_id and y.company_id = b.company_id and y.status = 'OPEN'
         cross join lookup_option t
         where b.tenant_id = p_tenant and t.list_code = 'document_type' and t.active
           and not exists (select 1 from number_series s
                            where s.tenant_id = p_tenant and s.branch_id = b.id and s.doc_type = t.code
                              and s.device_id is null and (s.fy_id = y.id or not s.is_active))
         -- Short codes first, so a long one's initials never take a short one's own code.
         order by b.created_at, b.id, y.start_date, length(t.code) > 4, t.sort_order, t.code
    loop
        v_base := left(case when length(r.code) > 4 and position('_' in r.code) > 0
                            then (select string_agg(left(w, 1), '' order by i)
                                    from unnest(string_to_array(r.code, '_')) with ordinality as x(w, i))
                            else replace(r.code, '_', '') end, 4);
        n := 1;
        v_prefix := v_base;
        while n < 1000 and exists (select 1 from number_series s
                                    where s.tenant_id = p_tenant and s.fy_id = r.fy_id and s.prefix = v_prefix) loop
            n := n + 1;
            v_prefix := left(v_base, 4 - length(n::text)) || n;
        end loop;
        insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, next_value, is_active,
                                   created_at, created_by, updated_at, updated_by)
        values (gen_random_uuid(), p_tenant, r.branch_id, r.code, r.fy_id, v_prefix, 5, 1, true, p_at, p_by, p_at, p_by)
        on conflict do nothing;
        get diagnostics v_rows = row_count;
        v_added := v_added + v_rows;
    end loop;
    return v_added;
end $$;

-- 2. Payment modes: the ones a new business starts with (Marunthagam-wide list, not tenant-owned). The ledger follows
--    V202612183100: cash settles to the cash ledger, the others to the default bank ledger.
create table starter_payment_mode (
    code               varchar(10)  primary key,
    name               varchar(60)  not null,
    ledger_system_code varchar(30)  not null references system_ledger (system_code),
    sort_order         integer      not null unique,
    constraint ck_starter_payment_mode_code check (code ~ '^[A-Z0-9]{1,10}$')
);
insert into starter_payment_mode (code, name, ledger_system_code, sort_order) values
    ('CASH', 'Cash', 'CASH', 1),
    ('UPI', 'UPI', 'BANK_DEFAULT', 2),
    ('CARD', 'Card', 'BANK_DEFAULT', 3),
    ('CHEQUE', 'Cheque', 'BANK_DEFAULT', 4),
    ('BANK', 'Bank transfer', 'BANK_DEFAULT', 5);

-- Only for a business without any mode: one that made its own list keeps exactly that list.
create function add_default_payment_modes(p_tenant uuid, p_by uuid, p_at timestamptz) returns integer
    language plpgsql as $$
declare
    v_added integer;
begin
    if exists (select 1 from payment_mode m where m.tenant_id = p_tenant) then
        return 0;
    end if;
    insert into payment_mode (id, tenant_id, code, name, ledger_system_code, is_active, created_at, created_by,
                              updated_at, updated_by)
    select gen_random_uuid(), p_tenant, s.code, s.name, s.ledger_system_code, true, p_at, p_by, p_at, p_by
      from starter_payment_mode s order by s.sort_order
    on conflict do nothing;
    get diagnostics v_added = row_count;
    return v_added;
end $$;

-- 3. The businesses that exist today.
select add_default_number_series(t.id, null, now()), add_default_payment_modes(t.id, null, now()) from tenant t;
