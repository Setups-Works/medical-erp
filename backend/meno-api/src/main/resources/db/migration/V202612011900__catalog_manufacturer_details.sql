-- catalog: Manufacturer master (/masters/manufacturers, CAT-16). Adds to manufacturer what a company page needs: whether it
-- makes medicines, sells them (marketer) or both, its GSTIN and contact details. Existing rows (added on the fly from Edit
-- medicine) become "manufacturer" with no details. GSTIN checks that need the state list (chars 1-2) are made by the
-- service; the database holds the format, uniqueness and the rest of the shape. Access uses catalog.item.manage (OW BM IM).

alter table manufacturer
    add column is_manufacturer boolean      not null default true,
    add column is_marketer     boolean      not null default false,
    add column gstin           varchar(15),
    add column contact_person  varchar(100),
    add column phone           varchar(10),
    add column email           varchar(254),
    add column address         varchar(300),
    add constraint ck_manufacturer_role check (is_manufacturer or is_marketer),
    add constraint ck_manufacturer_gstin check (gstin is null or gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'),
    add constraint ck_manufacturer_contact check (contact_person is null or length(btrim(contact_person)) between 1 and 100),
    add constraint ck_manufacturer_phone check (phone is null or phone ~ '^[6-9][0-9]{9}$'),
    add constraint ck_manufacturer_email check (email is null or email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$'),
    add constraint ck_manufacturer_address check (address is null or length(btrim(address)) between 1 and 300);

-- One company per GSTIN in a tenant.
create unique index ux_manufacturer_tenant_gstin on manufacturer (tenant_id, gstin) where gstin is not null;
