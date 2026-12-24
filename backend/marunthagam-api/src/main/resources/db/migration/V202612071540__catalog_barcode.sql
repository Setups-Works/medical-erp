-- catalog: Barcodes (CAT-04). A medicine has any number of barcodes (the manufacturer's EAN on the strip, the carton's
-- GTIN-14, the pharmacy's own label); a barcode belongs to one medicine of the business, so a scan finds one answer.
--
-- Kinds, builder's rules, Prakalya to confirm: EAN13 / EAN8 / UPCA / GTIN14 are digits of that length with a valid GS1
-- check digit (checked here too: gs1_check_ok); INTERNAL is an EAN-13 the pharmacy printed itself, generated from a
-- per-business counter and starting with 2 (GS1 reserves the 20x-29x prefixes for in-store use, so it can never clash with
-- a manufacturer's code); OTHER is any other supplier code of 3-48 letters, digits or . _ / -. A code is unique per
-- business ignoring case. Barcodes are plain master data: removing one is allowed (and audited), nothing refers to it yet.

-- GS1 check digit: payload digits weighted 3, 1, 3, 1 ... from the right, check = (10 - sum mod 10) mod 10.
create function gs1_check_ok(code text) returns boolean
    language sql immutable parallel safe as
$$
select case
           when code !~ '^[0-9]{8,14}$' then false
           else (10 - coalesce((select sum(substr(code, i, 1)::int * case when (length(code) - 1 - i) % 2 = 0 then 3 else 1 end)
                                  from generate_series(1, length(code) - 1) i), 0) % 10) % 10
                    = substr(code, length(code), 1)::int
           end
$$;

create table barcode (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    item_id     uuid         not null,
    code        varchar(48)  not null,
    kind        varchar(10)  not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint fk_barcode_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_barcode_code check (code ~ '^[A-Za-z0-9._/-]{3,48}$'),
    constraint ck_barcode_kind check (kind in ('EAN13', 'EAN8', 'UPCA', 'GTIN14', 'INTERNAL', 'OTHER')),
    constraint ck_barcode_shape check (case kind
        when 'EAN13' then code ~ '^[0-9]{13}$' and gs1_check_ok(code)
        when 'EAN8' then code ~ '^[0-9]{8}$' and gs1_check_ok(code)
        when 'UPCA' then code ~ '^[0-9]{12}$' and gs1_check_ok(code)
        when 'GTIN14' then code ~ '^[0-9]{14}$' and gs1_check_ok(code)
        when 'INTERNAL' then code ~ '^2[0-9]{12}$' and gs1_check_ok(code)
        else true end)
);
-- One scan, one medicine: unique in the business whatever the case.
create unique index ux_barcode_tenant_code on barcode (tenant_id, lower(code));
create index ix_barcode_tenant_item on barcode (tenant_id, item_id, created_at);

alter table barcode enable row level security;
create policy tenant_isolation on barcode using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Last number used for the business's own (INTERNAL) barcodes; one row per business, bumped atomically.
create table barcode_counter (
    tenant_id   uuid         primary key references tenant (id),
    last_value  bigint       not null,
    updated_at  timestamptz  not null,
    constraint ck_barcode_counter check (last_value between 0 and 99999999999)
);
alter table barcode_counter enable row level security;
create policy tenant_isolation on barcode_counter using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
