-- tenancy: the practice company (AUT-12, ONBOARDING.md step 13). Billing, purchase, returns and the day book exist now,
-- so practice mode opens a real company to try them in. It is its own tenant, one per practice session: nothing made in
-- it can reach the pharmacy's reports, GST figures, stock or number series, because no query crosses tenants (RLS).
-- When practice ends, or the business goes live, the practice company is closed (suspended). It is not erased: the stock
-- ledger and posted documents refuse deletes by design.

-- PLT-38's list of practice businesses gets a kind: the owner's own copy (one per business) or a tour company.
alter table tenant_sandbox add column kind varchar(10) not null default 'COPY';
alter table tenant_sandbox add constraint ck_tenant_sandbox_kind check (kind in ('COPY', 'TOUR'));
alter table tenant_sandbox drop constraint uq_tenant_sandbox_source;
create unique index ux_tenant_sandbox_copy on tenant_sandbox (source_tenant_id) where kind = 'COPY';
create index ix_tenant_sandbox_source on tenant_sandbox (source_tenant_id, kind);

alter table practice_session add column practice_tenant_id uuid unique references tenant (id);
-- Sessions started before the practice company existed have nothing to open: they end here and can be started again.
update practice_session set status = 'ENDED', ended_at = greatest(now(), started_at), updated_at = now(), version = version + 1
 where status = 'ACTIVE';
alter table practice_session add constraint ck_practice_session_company check (status = 'ENDED' or practice_tenant_id is not null);

update practice_tour_step set available = true;
update practice_tour_step set description = 'Enter a bill from the practice supplier and post it. The stock goes up.' where code = 'PURCHASE';
update practice_tour_step set description = 'F2 finds a medicine, F9 takes the payment, F10 saves the bill.' where code = 'BILL';
update practice_tour_step set description = 'Take back a medicine from your practice bill and post the return.' where code = 'RETURN';
update practice_tour_step set description = 'See the purchase, the bill and the return in one day.' where code = 'DAY_BOOK';

-- What a practice company starts with (platform lists, no tenant). Made-up products and people, never real ones.
create table practice_sample_item (
    code             varchar(30)    primary key,
    sort_order       integer        not null unique,
    name             varchar(200)   not null,
    composition      varchar(500)   not null,
    manufacturer     varchar(200)   not null,
    hsn_code         varchar(8)     not null,
    gst_rate         numeric(7,4)   not null,
    pack_type        varchar(40)    not null,
    pack_quantity    numeric(14,3)  not null,
    pack_label       varchar(120)   not null,
    barcode          varchar(48)    not null unique,
    mrp              numeric(18,4)  not null,
    purchase_rate    numeric(18,4)  not null,
    batch_no         varchar(40)    not null,
    expiry_months    integer        not null,
    opening_qty      numeric(18,4)  not null,
    constraint ck_practice_sample_item_hsn check (hsn_code ~ '^[0-9]{4}([0-9]{2}){0,2}$'),
    constraint ck_practice_sample_item_rate check (gst_rate between 0 and 100),
    constraint ck_practice_sample_item_price check (purchase_rate > 0 and mrp > purchase_rate),
    constraint ck_practice_sample_item_stock check (opening_qty > 0 and pack_quantity > 0 and expiry_months > 0)
);
-- GST on medicines: 5% since 22-09-2025 (RESEARCHED_ANSWERS.md R-01). One rate per HSN code.
insert into practice_sample_item (code, sort_order, name, composition, manufacturer, hsn_code, gst_rate, pack_type, pack_quantity, pack_label, barcode, mrp, purchase_rate, batch_no, expiry_months, opening_qty) values
    ('PRAC-01', 1, 'Practice Fever Tablet 500', 'Paracetamol 500 mg', 'Practice Labs', '30049099', 5, 'STRIP', 10, 'Strip of 10', '2000000000015', 20.00, 12.00, 'PF500A', 18, 50),
    ('PRAC-02', 2, 'Practice Cold Tablet', 'Cetirizine 10 mg', 'Practice Labs', '30049099', 5, 'STRIP', 10, 'Strip of 10', '2000000000022', 35.00, 21.00, 'PC10A', 20, 40),
    ('PRAC-03', 3, 'Practice Acidity Tablet', 'Famotidine 20 mg', 'Practice Labs', '30049099', 5, 'STRIP', 15, 'Strip of 15', '2000000000039', 45.00, 28.00, 'PA20A', 24, 30),
    ('PRAC-04', 4, 'Practice Cough Syrup', 'Ambroxol 30 mg / 5 ml', 'Practice Remedies', '30049099', 5, 'BOTTLE', 1, 'Bottle of 100 ml', '2000000000046', 95.00, 60.00, 'PS100A', 14, 20),
    ('PRAC-05', 5, 'Practice Rehydration Sachet', 'Oral rehydration salts', 'Practice Remedies', '30049099', 5, 'SACHET', 1, 'Sachet of 21 g', '2000000000053', 22.00, 14.00, 'PR21A', 30, 60);

create table practice_sample_party (
    code         varchar(30)   primary key,
    party_type   varchar(10)   not null,
    name         varchar(200)  not null,
    credit_days  integer,
    constraint ck_practice_sample_party_type check (party_type in ('SUPPLIER', 'CUSTOMER'))
);
insert into practice_sample_party (code, party_type, name, credit_days) values
    ('PRAC-SUP', 'SUPPLIER', 'Practice Distributors', 30),
    ('PRAC-CUS', 'CUSTOMER', 'Practice Customer', null);

-- MENO staff count real customers only: a practice company is not a customer (the owner's PLT-38 copy still shows).
create or replace function platform_customer_usage()
    returns table (tenant_id uuid, users bigint, branches bigint, steps_done bigint)
    language sql stable security definer set search_path = public, pg_temp
as $$
    select t.id,
           (select count(*) from app_user u where u.tenant_id = t.id and u.status = 'ACTIVE'),
           (select count(*) from branch b where b.tenant_id = t.id),
           (select count(*) from onboarding_progress p
              join onboarding_step s on s.code = p.step
             where p.tenant_id = t.id and p.status = 'DONE' and s.required and s.available)
      from tenant t
     where app_platform()
       and not exists (select 1 from tenant_sandbox x where x.tenant_id = t.id and x.kind = 'TOUR')
$$;

create or replace function platform_usage()
    returns table (tenant_id uuid, invoices_today bigint, invoices_month bigint, devices bigint)
    language sql stable security definer set search_path = public, pg_temp
as $$
    select t.id,
           (select count(*) from sales_invoice i
             where i.tenant_id = t.id and i.status = 'POSTED'
               and i.doc_date = (now() at time zone 'Asia/Kolkata')::date),
           (select count(*) from sales_invoice i
             where i.tenant_id = t.id and i.status = 'POSTED'
               and i.doc_date >= date_trunc('month', (now() at time zone 'Asia/Kolkata'))::date),
           (select count(*) from device d where d.tenant_id = t.id and d.status = 'ACTIVE')
      from tenant t
     where app_platform()
       and not exists (select 1 from tenant_sandbox x where x.tenant_id = t.id and x.kind = 'TOUR')
$$;
