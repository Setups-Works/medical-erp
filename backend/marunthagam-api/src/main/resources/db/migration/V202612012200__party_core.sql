-- party: the core party table (DATA_MODEL.md `party`) for the Supplier list (/masters/suppliers, PTY-01). Kept to the
-- columns the list needs; contacts, addresses, licences, banks, credit limit and opening balance are separate
-- tables / columns that come with the Add supplier (P6) and Supplier details (P2) pages. Nothing creates parties yet.
-- party_type is the closed structural set of DATA_MODEL.md (it decides which screens and rules apply), not a
-- business list. The GSTIN state-code check against `state` is made by the service on write (Add supplier page);
-- the database holds the shape, the state_code foreign key and uniqueness.

create table party (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    party_type  varchar(10)   not null,
    code        varchar(30),
    name        varchar(200)  not null,
    print_name  varchar(200),
    gstin       varchar(15),
    state_code  char(2)       references state (code),
    phone       varchar(10),
    credit_days integer,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_party_type check (party_type in ('SUPPLIER', 'CUSTOMER', 'RETAILER', 'DOCTOR')),
    constraint ck_party_code check (code is null or code ~ '^[A-Za-z0-9/_-]{1,30}$'),
    constraint ck_party_name check (length(btrim(name)) between 1 and 200 and name !~ '[[:cntrl:]]'),
    constraint ck_party_print_name check (print_name is null
        or (length(btrim(print_name)) between 1 and 200 and print_name !~ '[[:cntrl:]]')),
    constraint ck_party_gstin check (gstin is null or gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'),
    constraint ck_party_phone check (phone is null or phone ~ '^[6-9][0-9]{9}$'),
    constraint ck_party_credit_days check (credit_days is null or credit_days >= 0),
    constraint uq_party_tenant_id unique (id, tenant_id)
);

-- One code per tenant (any case); one name per tenant and type ignoring case and extra spaces; one GSTIN per type.
create unique index ux_party_tenant_code on party (tenant_id, lower(code)) where code is not null;
create unique index ux_party_tenant_type_name
    on party (tenant_id, party_type, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));
create unique index ux_party_tenant_type_gstin on party (tenant_id, party_type, gstin) where gstin is not null;
create index ix_party_tenant_type_name on party (tenant_id, party_type, lower(name), id);

alter table party enable row level security;
create policy tenant_isolation on party using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permission (seed, VALIDATION_AND_BUSINESS_RULES.md §3) ----------
-- PAGES.md: /masters/suppliers is for OW BM IM AC. (party.supplier.create exists since V202611262400.)
insert into permission (code, description) values
    ('party.supplier.view', 'See the supplier list and details');

insert into role_permission (role, permission_code) values
    ('OWNER', 'party.supplier.view'),
    ('BRANCH_MANAGER', 'party.supplier.view'),
    ('INVENTORY_MANAGER', 'party.supplier.view'),
    ('ACCOUNTANT', 'party.supplier.view');
