-- pricing: free-quantity schemes (PRC-04, /wholesale/free-quantity). One row = "buy <buy_qty>, get <free_qty> free" for
-- one medicine, used on sales, purchases or both, from valid_from to valid_to (open-ended when null). Invoices don't
-- read it yet (the invoice pages come later); when they do, they snapshot the scheme onto the line (rule 6).
-- Builder's rules, Prakalya to confirm (Hub #1126): quantities above 0 and below 100000 with up to 3 decimals (so a
-- half scheme "10 + 0.5" fits); no two ACTIVE schemes for the same medicine whose use and dates overlap.
-- This is its own table, not the P5 trade "scheme" table of PRC-05 (percentage and value schemes).

create table free_qty_scheme (
    id           uuid          primary key,
    tenant_id    uuid          not null references tenant (id),
    item_id      uuid          not null references item (id),
    applies_to   varchar(10)   not null,
    buy_qty      numeric(14,3) not null,
    free_qty     numeric(14,3) not null,
    valid_from   date          not null,
    valid_to     date,
    active       boolean       not null default true,
    notes        varchar(200),
    created_at   timestamptz   not null,
    created_by   uuid,
    updated_at   timestamptz   not null,
    updated_by   uuid,
    version      bigint        not null default 0,
    -- The closed list of uses: on sales invoices, on purchase invoices, or both.
    constraint ck_free_qty_scheme_applies_to check (applies_to in ('SALE', 'PURCHASE', 'BOTH')),
    constraint ck_free_qty_scheme_buy check (buy_qty > 0 and buy_qty < 100000),
    constraint ck_free_qty_scheme_free check (free_qty > 0 and free_qty < 100000),
    constraint ck_free_qty_scheme_dates check (valid_to is null or valid_to >= valid_from),
    constraint ck_free_qty_scheme_notes check (notes is null or length(btrim(notes)) between 1 and 200)
);
create index ix_free_qty_scheme_item on free_qty_scheme (tenant_id, item_id, valid_from);

alter table free_qty_scheme enable row level security;
create policy tenant_isolation on free_qty_scheme using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- No overlap between active schemes of one medicine. An exclusion constraint would need btree_gist, which a managed
-- server may not allow (see pg_trgm in V202611301000), so a trigger checks it under a per-medicine advisory lock:
-- two concurrent saves for the same medicine are serialised and the second one sees the first.
create function free_qty_scheme_no_overlap() returns trigger language plpgsql as $$
begin
    if not new.active then
        return new;
    end if;
    perform pg_advisory_xact_lock(hashtextextended('free_qty_scheme:' || new.tenant_id::text || ':' || new.item_id::text, 0));
    if exists (
        select 1 from free_qty_scheme s
         where s.tenant_id = new.tenant_id and s.item_id = new.item_id and s.id <> new.id and s.active
           and (s.applies_to = 'BOTH' or new.applies_to = 'BOTH' or s.applies_to = new.applies_to)
           and s.valid_from <= coalesce(new.valid_to, 'infinity'::date)
           and new.valid_from <= coalesce(s.valid_to, 'infinity'::date)) then
        raise exception 'free_qty_scheme overlaps another active scheme for this medicine'
            using errcode = 'exclusion_violation', constraint = 'ex_free_qty_scheme_overlap';
    end if;
    return new;
end $$;
create trigger trg_free_qty_scheme_no_overlap before insert or update on free_qty_scheme
    for each row execute function free_qty_scheme_no_overlap();

-- ---------- permissions (seed) ----------
-- PAGES.md: Free quantity management is for OW WM. There is no Wholesale Manager role yet, so the owner gets both;
-- a WM role (and its grants) comes with the wholesale roles.
insert into permission_module (code, label, sort_order) values ('pricing', 'Pricing & schemes', 9);
insert into permission (code, description) values
    ('pricing.scheme.view', 'See free-quantity schemes'),
    ('pricing.scheme.manage', 'Add, change and switch off free-quantity schemes');
insert into role_permission (role, permission_code) values
    ('OWNER', 'pricing.scheme.view'),
    ('OWNER', 'pricing.scheme.manage');
