-- LIC-10: a renewal key can wait for its start date (status SCHEDULED), at most one per business, and an upgrade may
-- record the pro-rata credit MENO owes for the unused days of the old plan (R-38; off by default).
alter table license drop constraint ck_license_status;
alter table license add constraint ck_license_status
    check (status in ('ISSUED', 'SCHEDULED', 'ACTIVE', 'SUSPENDED', 'REVOKED'));
alter table license drop constraint ck_license_binding;
alter table license add constraint ck_license_binding check (
    (status = 'ISSUED' and tenant_id is null and activated_at is null)
    or (status in ('SCHEDULED', 'ACTIVE', 'SUSPENDED') and tenant_id is not null and activated_at is not null)
    or status = 'REVOKED');
alter table license add column prorata_credit numeric(18,4);
alter table license add constraint ck_license_prorata_credit check (prorata_credit is null or prorata_credit >= 0);
create unique index ux_license_tenant_scheduled on license (tenant_id) where status = 'SCHEDULED';
