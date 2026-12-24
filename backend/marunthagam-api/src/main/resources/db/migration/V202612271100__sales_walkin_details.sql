-- POS-30: what a walk-in gives at the counter, kept as a snapshot on the bill (no customer record).
alter table sales_invoice
    add column walkin_mobile varchar(10),
    add column walkin_age smallint,
    add column walkin_gender varchar(10),
    add column walkin_address varchar(300),
    add column walkin_consent_at timestamptz,
    add constraint sales_invoice_walkin_mobile check (walkin_mobile is null or walkin_mobile ~ '^[6-9][0-9]{9}$'),
    add constraint sales_invoice_walkin_age check (walkin_age is null or walkin_age between 0 and 130),
    add constraint sales_invoice_walkin_consent check (walkin_mobile is null or walkin_consent_at is not null),
    add constraint sales_invoice_walkin_only check (party_id is null
        or (walkin_mobile is null and walkin_age is null and walkin_gender is null and walkin_address is null));

create index sales_invoice_walkin_mobile_idx on sales_invoice (tenant_id, walkin_mobile) where walkin_mobile is not null;
