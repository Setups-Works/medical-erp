-- party: the fields and child tables the Add supplier / Add customer pages need (PTY-01/02/03, PTY-16, 17, 18, 19, 24).
-- Rules marked "mine" are the builder's choices; Prakalya (BA) to confirm:
--   * a party has exactly one primary contact and exactly one billing address (shipping / godown are extra rows);
--   * the GSTIN requirement per GST registration type is DATA (party_registration_type.gstin_rule), taken from
--     FRS-validation-catalogue.md §2.1 (required for Regular / Composition / SEZ, none for Unregistered / Overseas);
--   * the drug licence forms listed are the six the catalogue and MASTER_FIELDS.md name; ⚠ the list and any
--     state-wise number format are still to be confirmed (RULES_TO_CONFIRM.md PTY-19);
--   * party codes come from a per-pharmacy, per-party-type counter (party_code_series), not from number_series,
--     which is per branch + financial year and prints the year (a party code must not change with the year).

-- ---------- option lists (platform data, rule 13) ----------
-- Already there from V202612051800 and reused: vendor_type (supplier types), customer_type (retail, retailer,
-- hospital, clinic, institution; its DOCTOR option is not offered here, doctors have their own master, PTY-05) and
-- rate_tax_mode (exclusive / inclusive of GST).
insert into lookup_option (list_code, code, label, sort_order) values
    ('party_contact_type', 'PRIMARY', 'Primary', 1),
    ('party_contact_type', 'ACCOUNTS', 'Accounts', 2),
    ('party_contact_type', 'ORDERS', 'Orders', 3),
    ('party_contact_type', 'SALES_REP', 'Sales rep', 4),
    ('party_address_type', 'BILLING', 'Billing', 1),
    ('party_address_type', 'SHIPPING', 'Shipping', 2),
    ('party_address_type', 'GODOWN', 'Godown', 3),
    ('party_licence_kind', 'DRUG', 'Drug licence', 1),
    ('party_licence_kind', 'FSSAI', 'FSSAI licence', 2),
    ('party_licence_kind', 'NDPS', 'Narcotic (NDPS) licence', 3),
    ('drug_licence_form', '20', 'Form 20', 1),
    ('drug_licence_form', '21', 'Form 21', 2),
    ('drug_licence_form', '20B', 'Form 20B', 3),
    ('drug_licence_form', '21B', 'Form 21B', 4),
    ('drug_licence_form', '20C', 'Form 20C', 5),
    ('drug_licence_form', '21C', 'Form 21C', 6),
    -- The label is the default prefix of the party code counter of that party type.
    ('party_code_prefix', 'SUPPLIER', 'SUP', 1),
    ('party_code_prefix', 'CUSTOMER', 'CUS', 2),
    ('party_code_prefix', 'RETAILER', 'RET', 3);

-- GST registration types of a party and what each means for the GSTIN (PTY-24, catalogue §2.1).
-- input_credit: null = not confirmed (only the two the docs state are filled: composition and unregistered give none).
create table party_registration_type (
    code          varchar(20)  primary key,
    label         varchar(100) not null,
    sort_order    integer      not null,
    gstin_rule    varchar(12)  not null,
    input_credit  boolean,
    active        boolean      not null default true,
    constraint ck_party_registration_code check (code ~ '^[A-Z0-9_]+$'),
    constraint ck_party_registration_rule check (gstin_rule in ('REQUIRED', 'OPTIONAL', 'NOT_ALLOWED'))
);
insert into party_registration_type (code, label, sort_order, gstin_rule, input_credit) values
    ('REGULAR', 'Regular', 1, 'REQUIRED', true),
    ('COMPOSITION', 'Composition', 2, 'REQUIRED', false),
    ('UNREGISTERED', 'Unregistered', 3, 'NOT_ALLOWED', false),
    ('SEZ', 'SEZ', 4, 'REQUIRED', null),
    ('OVERSEAS', 'Overseas', 5, 'NOT_ALLOWED', null);

-- ---------- party: new columns ----------
alter table party
    add column party_kind         varchar(30),
    -- Which option list party_kind comes from, so one foreign key keeps it to that list.
    add column party_kind_list    varchar(50) generated always as (
        case party_type when 'SUPPLIER' then 'vendor_type' when 'CUSTOMER' then 'customer_type'
                        when 'RETAILER' then 'customer_type' end) stored,
    add column registration_type  varchar(20) references party_registration_type (code),
    add column rate_mode          varchar(10),
    add column credit_limit       numeric(18,4),
    add constraint fk_party_kind foreign key (party_kind_list, party_kind) references lookup_option (list_code, code),
    -- A retailer-type customer is a RETAILER party and nothing else is.
    add constraint ck_party_kind_retailer check (party_kind is null or (party_type = 'RETAILER') = (party_kind = 'RETAILER')),
    -- Doctors have their own master (PTY-05): no kind here, and the customer_type option DOCTOR is never a party kind.
    add constraint ck_party_kind_scope check (party_kind is null or (party_type <> 'DOCTOR' and party_kind <> 'DOCTOR')),
    add constraint ck_party_rate_mode check (rate_mode is null or rate_mode in ('EXCLUSIVE', 'INCLUSIVE')),
    add constraint ck_party_credit_limit check (credit_limit is null or (credit_limit >= 0 and credit_limit < 10000000000000));
-- The GSTIN rule of a registration type is data, so the service (not a CHECK) enforces it.

-- ---------- party_contact (PTY-17) ----------
create table party_contact (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    party_id      uuid         not null,
    contact_type  varchar(50)  not null,
    type_list     varchar(50)  generated always as ('party_contact_type') stored,
    person        varchar(100) not null,
    designation   varchar(100),
    email         varchar(254),
    mobile        varchar(10),
    office_no     varchar(20),
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint fk_party_contact_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint fk_party_contact_type foreign key (type_list, contact_type) references lookup_option (list_code, code),
    constraint ck_party_contact_person check (length(btrim(person)) between 1 and 100 and person !~ '[[:cntrl:]]'),
    constraint ck_party_contact_designation check (designation is null
        or (length(btrim(designation)) between 1 and 100 and designation !~ '[[:cntrl:]]')),
    constraint ck_party_contact_email check (email is null
        or (length(email) <= 254 and email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$')),
    constraint ck_party_contact_mobile check (mobile is null or mobile ~ '^[6-9][0-9]{9}$'),
    -- ⚠ landline format (STD code, length) is to be confirmed; digits, spaces, + ( ) - only for now.
    constraint ck_party_contact_office check (office_no is null or office_no ~ '^[0-9 ()+-]{6,20}$'),
    constraint ck_party_contact_primary_mobile check (contact_type <> 'PRIMARY' or mobile is not null)
);
create index ix_party_contact_party on party_contact (tenant_id, party_id);
-- Exactly one primary contact per party (the service insists on one; the index forbids two).
create unique index ux_party_contact_primary on party_contact (tenant_id, party_id) where contact_type = 'PRIMARY';
alter table party_contact enable row level security;
create policy tenant_isolation on party_contact using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- party_address (PTY-18) ----------
create table party_address (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    party_id      uuid         not null,
    address_type  varchar(50)  not null,
    type_list     varchar(50)  generated always as ('party_address_type') stored,
    name          varchar(100),
    line1         varchar(200) not null,
    line2         varchar(200),
    pincode       varchar(6)   not null,
    state_code    char(2)      not null references state (code),
    district      varchar(100),
    city          varchar(100) not null,
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint fk_party_address_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint fk_party_address_type foreign key (type_list, address_type) references lookup_option (list_code, code),
    constraint ck_party_address_name check (name is null or (length(btrim(name)) between 1 and 100 and name !~ '[[:cntrl:]]')),
    constraint ck_party_address_line1 check (length(btrim(line1)) between 1 and 200 and line1 !~ '[[:cntrl:]]'),
    constraint ck_party_address_line2 check (line2 is null or (length(btrim(line2)) between 1 and 200 and line2 !~ '[[:cntrl:]]')),
    constraint ck_party_address_pin check (pincode ~ '^[1-9][0-9]{5}$'),
    constraint ck_party_address_district check (district is null or (length(btrim(district)) between 1 and 100 and district !~ '[[:cntrl:]]')),
    constraint ck_party_address_city check (length(btrim(city)) between 1 and 100 and city !~ '[[:cntrl:]]')
);
create index ix_party_address_party on party_address (tenant_id, party_id);
-- One billing address per party (shipping and godown addresses can be many).
create unique index ux_party_address_billing on party_address (tenant_id, party_id) where address_type = 'BILLING';
alter table party_address enable row level security;
create policy tenant_isolation on party_address using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- party_licence (PTY-19, subset: no scan upload, no expiry reminders) ----------
create table party_licence (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    party_id    uuid         not null,
    kind        varchar(50)  not null,
    kind_list   varchar(50)  generated always as ('party_licence_kind') stored,
    form        varchar(50),
    form_list   varchar(50)  generated always as (case kind when 'DRUG' then 'drug_licence_form' end) stored,
    number      varchar(40)  not null,
    valid_from  date,
    valid_to    date         not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint fk_party_licence_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint fk_party_licence_kind foreign key (kind_list, kind) references lookup_option (list_code, code),
    constraint fk_party_licence_form foreign key (form_list, form) references lookup_option (list_code, code),
    -- A drug licence names its form; the other kinds have none.
    constraint ck_party_licence_form check ((kind = 'DRUG') = (form is not null)),
    constraint ck_party_licence_number check (length(btrim(number)) between 3 and 40 and number !~ '[[:cntrl:]]'),
    constraint ck_party_licence_fssai check (kind <> 'FSSAI' or number ~ '^[0-9]{14}$'),
    constraint ck_party_licence_dates check (valid_from is null or valid_from <= valid_to)
);
create index ix_party_licence_party on party_licence (tenant_id, party_id);
create index ix_party_licence_expiry on party_licence (tenant_id, valid_to);
create unique index ux_party_licence_number on party_licence
    (tenant_id, party_id, kind, coalesce(form, ''), lower(btrim(number)));
alter table party_licence enable row level security;
create policy tenant_isolation on party_licence using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- party_code_series (PTY-16): the counter behind an automatic party code ----------
create table party_code_series (
    tenant_id   uuid         not null references tenant (id),
    party_type  varchar(10)  not null,
    prefix      varchar(10)  not null,
    padding     smallint     not null default 6,
    -- The number the NEXT automatic code gets. Moved by one atomic upsert in the creating transaction.
    next_value  bigint       not null default 1,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    primary key (tenant_id, party_type),
    constraint ck_party_code_series_type check (party_type in ('SUPPLIER', 'CUSTOMER', 'RETAILER', 'DOCTOR')),
    constraint ck_party_code_series_prefix check (prefix ~ '^[A-Z0-9]{1,10}$'),
    constraint ck_party_code_series_padding check (padding between 1 and 9),
    constraint ck_party_code_series_next check (next_value >= 1),
    -- prefix + '-' + padding digits must fit the 30 characters of party.code.
    constraint ck_party_code_series_length check (length(prefix) + 1 + padding <= 30)
);
alter table party_code_series enable row level security;
create policy tenant_isolation on party_code_series using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permissions (PAGES.md: Add supplier = OW BM IM, Add customer = OW BM BO WM) ----------
-- party.supplier.create / party.customer.create exist since V202611262400 (OWNER only). The wholesale manager has
-- no seeded role yet, so a tenant grants it to a custom role.
insert into role_permission (role, permission_code) values
    ('BRANCH_MANAGER', 'party.supplier.create'),
    ('INVENTORY_MANAGER', 'party.supplier.create'),
    ('BRANCH_MANAGER', 'party.customer.create'),
    ('BILLING_OPERATOR', 'party.customer.create');
