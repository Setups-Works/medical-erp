-- Prescription capture (CMP-03, POS-06): the prescriber. Rule 65(3) (COMPLIANCE.md, Schedule H / H1 rows) has the
-- register carry the prescriber's name and address. The doctor master is mutable, so the name is copied onto the
-- prescription as a snapshot (the address stays on the master; the register report joins it). Optional: whether a
-- capture without a prescriber is refused for a schedule is a sale-blocking rule that waits for billing (POS-06).
alter table prescription add column doctor_id uuid;
alter table prescription add column doctor_name_snapshot varchar(200);

alter table prescription add constraint fk_prescription_doctor_tenant
    foreign key (doctor_id, tenant_id) references doctor (id, tenant_id);
alter table prescription add constraint ck_prescription_doctor_pair
    check ((doctor_id is null) = (doctor_name_snapshot is null));
alter table prescription add constraint ck_prescription_doctor_name
    check (doctor_name_snapshot is null or length(btrim(doctor_name_snapshot)) between 1 and 200);

create index ix_prescription_tenant_doctor on prescription (tenant_id, doctor_id) where doctor_id is not null;
