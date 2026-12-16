-- Prescription register particulars (CMP-03, POS-06). Rule 65(3) (docs/compliance/COMPLIANCE.md, Schedule H / H1 rows)
-- has the register carry the patient's address and, per supply, the drug, quantity, manufacturer, batch number and
-- expiry date. The patient address is restricted data: it is sealed like the patient name (own data key, same
-- tenant + record binding) and the four columns are all set or all null. Supplies are plain rows: they are register
-- entries, written once with the capture and never changed or deleted (trigger). Whether an address is required for a
-- given schedule is not confirmed (Prakalya), so it stays optional here.
alter table prescription add column patient_address_ciphertext bytea;
alter table prescription add column patient_address_nonce bytea;
alter table prescription add column patient_address_wrapped_key bytea;
alter table prescription add column patient_address_key_id varchar(100);

alter table prescription add constraint ck_prescription_address_sealed check (
    (patient_address_ciphertext is null and patient_address_nonce is null
        and patient_address_wrapped_key is null and patient_address_key_id is null)
    or (octet_length(patient_address_ciphertext) > 0 and octet_length(patient_address_nonce) = 12
        and octet_length(patient_address_wrapped_key) > 0 and patient_address_key_id is not null));

create table prescription_line (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    prescription_id uuid          not null,
    line_no         smallint      not null,
    drug_name       varchar(200)  not null,
    quantity        numeric(18,4) not null,
    manufacturer    varchar(200)  not null,
    batch_no        varchar(60)   not null,
    expiry_date     date          not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 1,
    constraint fk_prescription_line_prescription foreign key (prescription_id, tenant_id)
        references prescription (id, tenant_id),
    constraint uq_prescription_line_no unique (prescription_id, line_no),
    constraint ck_prescription_line_no check (line_no between 1 and 50),
    constraint ck_prescription_line_drug check (length(btrim(drug_name)) between 1 and 200),
    constraint ck_prescription_line_quantity check (quantity > 0 and quantity <= 1000000),
    constraint ck_prescription_line_manufacturer check (length(btrim(manufacturer)) between 1 and 200),
    constraint ck_prescription_line_batch check (length(btrim(batch_no)) between 1 and 60)
);
create index ix_prescription_line_tenant_parent on prescription_line (tenant_id, prescription_id, line_no);

alter table prescription_line enable row level security;
create policy tenant_isolation on prescription_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create function prescription_line_immutable() returns trigger language plpgsql as $$
begin
    raise exception 'Prescription register entries cannot be changed or deleted' using errcode = '23514';
end $$;
create trigger trg_prescription_line_immutable before update or delete on prescription_line
    for each row execute function prescription_line_immutable();
