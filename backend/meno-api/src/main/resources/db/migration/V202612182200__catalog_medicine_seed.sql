-- catalog / integrations: the optional bundled medicine list (CAT-10). OFF by default and EMPTY: MENO ships no medicine
-- data, because no written data licence is on file (R-30 / R-46). An operator who holds a licensed or own file can load
-- it (meno.integrations.medicine.provider = seed, ...seed.file = path); the Add medicine search then reads it instead
-- of a provider. Not tenant-owned (like ref_pincode): everyone reads, only the system load writes.
create table ref_medicine_seed (
    id            varchar(16)   primary key,
    name          varchar(200)  not null,
    composition   varchar(500),
    dosage_form   varchar(60),
    manufacturer  varchar(200),
    pack_type     varchar(40),
    pack_quantity numeric(12,3),
    packaging     varchar(120),
    mrp           numeric(18,4),
    data_source   varchar(100)  not null,
    loaded_at     timestamptz   not null,
    constraint ck_ref_medicine_seed_id check (id ~ '^SEED[A-F0-9]{12}$'),
    constraint ck_ref_medicine_seed_name check (length(btrim(name)) > 0),
    constraint ck_ref_medicine_seed_mrp check (mrp is null or mrp >= 0),
    constraint ck_ref_medicine_seed_qty check (pack_quantity is null or pack_quantity > 0)
);
create index ix_ref_medicine_seed_name on ref_medicine_seed (lower(name) text_pattern_ops);
create index ix_ref_medicine_seed_composition on ref_medicine_seed (lower(composition) text_pattern_ops);

alter table ref_medicine_seed enable row level security;
create policy read_all on ref_medicine_seed for select using (true);
create policy platform_write on ref_medicine_seed
    using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

-- A medicine filled from the list remembers where its values came from (INT-11).
alter table item drop constraint ck_item_source;
alter table item add constraint ck_item_source check (source in ('MANUAL', 'DRUGDB', 'SEED', 'PURCHASE_IMPORT'));
