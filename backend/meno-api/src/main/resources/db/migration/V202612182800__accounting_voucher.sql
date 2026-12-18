-- accounting: double-entry vouchers posted from documents (ACC-04), first user: a purchase invoice (PUR-07).
-- A voucher is immutable: a reversal is a second voucher with the sides swapped. Σ Dr = Σ Cr per voucher is enforced
-- by a deferred constraint trigger, so a half-posted voucher cannot commit. The posting engine finds ledgers by
-- system code, never by name (CHART_OF_ACCOUNTS.md rule); a system ledger is copied from system_ledger into the
-- tenant's ledger_account the first time it is needed, and a supplier's ledger is made the first time they are posted.
-- ⚠ The chart is a starting template; a CA confirms it before P5 (CHART_OF_ACCOUNTS.md).

alter table ledger_account
    add column system_code varchar(30),
    add column party_id    uuid,
    add constraint fk_ledger_account_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    add constraint ck_ledger_account_system_code check (system_code is null or system_code ~ '^[A-Z][A-Z0-9_]{0,29}$');
create unique index ux_ledger_account_system_code on ledger_account (tenant_id, system_code) where system_code is not null;
create unique index ux_ledger_account_party on ledger_account (tenant_id, party_id) where party_id is not null;

-- Reference data, the same for every tenant (contracts/reference-data/chart-of-accounts.v1.json).
create table system_ledger (
    system_code varchar(30) primary key,
    name        varchar(120) not null,
    kind        varchar(20)  not null,
    sort_order  integer      not null
);
insert into system_ledger (system_code, name, kind, sort_order) values
    ('PURCHASE', 'Purchase', 'EXPENSE', 1),
    ('FREIGHT_INWARD', 'Freight Inward', 'EXPENSE', 2),
    ('INPUT_CGST', 'Input CGST', 'ASSET', 3),
    ('INPUT_SGST', 'Input SGST', 'ASSET', 4),
    ('INPUT_IGST', 'Input IGST', 'ASSET', 5),
    ('ROUND_OFF', 'Round Off', 'EXPENSE', 6);

create table voucher (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    branch_id     uuid,
    voucher_type  varchar(30)   not null,
    voucher_date  date          not null,
    source_type   varchar(30)   not null,
    source_id     uuid          not null,
    narration     varchar(200),
    total         numeric(18,4) not null,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint ck_voucher_type check (voucher_type ~ '^[A-Z][A-Z_]{0,29}$'),
    constraint ck_voucher_source check (source_type ~ '^[A-Z][A-Z_]{0,29}$'),
    constraint ck_voucher_total check (total > 0),
    constraint uq_voucher_id_tenant unique (id, tenant_id),
    -- One voucher of a kind per source document: replaying an event cannot post twice.
    constraint uq_voucher_source unique (tenant_id, source_type, source_id, voucher_type)
);
create table voucher_entry (
    id         uuid          primary key,
    tenant_id  uuid          not null references tenant (id),
    voucher_id uuid          not null,
    line_no    integer       not null,
    ledger_id  uuid          not null,
    side       char(2)       not null,
    amount     numeric(18,4) not null,
    constraint fk_voucher_entry_voucher foreign key (voucher_id, tenant_id) references voucher (id, tenant_id),
    constraint fk_voucher_entry_ledger foreign key (ledger_id, tenant_id) references ledger_account (id, tenant_id),
    constraint ck_voucher_entry_side check (side in ('DR', 'CR')),
    constraint ck_voucher_entry_amount check (amount > 0 and amount < 10000000000000),
    constraint uq_voucher_entry_line unique (voucher_id, line_no)
);
create index ix_voucher_entry_ledger on voucher_entry (tenant_id, ledger_id);
create index ix_voucher_source on voucher (tenant_id, source_type, source_id);

alter table voucher enable row level security;
create policy tenant_isolation on voucher using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table voucher_entry enable row level security;
create policy tenant_isolation on voucher_entry using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create function voucher_balanced() returns trigger language plpgsql as $$
declare dr numeric; cr numeric;
begin
    select coalesce(sum(amount) filter (where side = 'DR'), 0), coalesce(sum(amount) filter (where side = 'CR'), 0)
      into dr, cr from voucher_entry where voucher_id = new.voucher_id and tenant_id = new.tenant_id;
    if dr <> cr then
        raise exception 'voucher % is not balanced (Dr % Cr %)', new.voucher_id, dr, cr using errcode = 'check_violation';
    end if;
    return null;
end $$;
create constraint trigger trg_voucher_balanced after insert on voucher_entry deferrable initially deferred
    for each row execute function voucher_balanced();

create function voucher_immutable() returns trigger language plpgsql as $$
begin
    raise exception 'a posted voucher is never changed or deleted; post a reversal' using errcode = 'check_violation';
end $$;
create trigger trg_voucher_immutable before update or delete on voucher for each row execute function voucher_immutable();
create trigger trg_voucher_entry_immutable before update or delete on voucher_entry for each row execute function voucher_immutable();
