-- Counter billing, the rest of /sales/pos (Hub #1298 / #1299): POS-05, POS-23, POS-24, POS-26, POS-30, MKT-07, CMP-13,
-- CAT-21, GST-01, INV-18. Rules and sources: docs/compliance/RESEARCHED_ANSWERS.md (R-34, R-54, R-69..R-71).

-- ---------- settings (rule 13) ----------
insert into lookup_option (list_code, code, label, sort_order) values
    ('counter_supply_place', 'BRANCH', 'Where the shop is (goods handed over at the counter)', 1),
    ('counter_supply_place', 'CUSTOMER_STATE', 'The saved customer''s state', 2),
    ('safety_ack_mode', 'OFF', 'No safety warnings', 1),
    ('safety_ack_mode', 'BILLER', 'Show warnings; whoever makes the bill confirms them', 2),
    ('safety_ack_mode', 'PHARMACIST', 'Show warnings; only a pharmacist or the owner confirms them', 3);

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code, pattern) values
    ('billing.counter_place_of_supply', 'LIST', 'counter_supply_place', 'BRANCH', null, null, 30,
     'GST place of supply at the counter', 'A sale handed over at the counter is billed with CGST and SGST. Choose the customer''s state only if your CA asks for IGST on out-of-state customers.', 'BILLING', null),
    ('pricing.near_expiry_discount_enabled', 'BOOLEAN', null, 'false', null, null, 30,
     'Suggest a discount on medicines close to expiry', 'The counter offers this discount on a batch inside the near-expiry days. Whoever bills decides.', 'PRICING', null),
    ('pricing.near_expiry_discount_percent', 'INTEGER', null, '10', 1, 100, 31,
     'Near-expiry discount %', 'Never more than the person''s own discount limit.', 'PRICING', null),
    ('pricing.recommend_expiry_weight', 'INTEGER', null, '50', 0, 100, 32,
     'Substitute ranking: weight of early expiry', 'How much an earlier expiry moves a medicine up the list of substitutes.', 'PRICING', null),
    ('pricing.recommend_margin_weight', 'INTEGER', null, '50', 0, 100, 33,
     'Substitute ranking: weight of margin', 'How much a better margin moves a medicine up the list of substitutes.', 'PRICING', null),
    ('pricing.convert_prescription_items', 'BOOLEAN', null, 'false', null, null, 34,
     'Offer lower-price equivalents for prescription medicines', 'Off: a medicine that needs a prescription is sold as prescribed. Turn on only if the prescriber agrees to substitution.', 'PRICING', null),
    ('compliance.safety_warnings', 'LIST', 'safety_ack_mode', 'PHARMACIST', null, null, 30,
     'Safety warnings while billing', 'Checks the customer''s recorded allergies, the same salt twice on a bill, and known interactions when the drug reference is on.', 'COMPLIANCE', null);

-- ---------- permissions ----------
insert into permission (code, description) values
    ('sales.bill.convert', 'Switch a bill line to a lower-price medicine with the same salts'),
    ('sales.bill.margin', 'See the margin of substitutes at the counter'),
    ('sales.safety.acknowledge', 'Confirm a patient safety warning on a bill'),
    ('sales.service.manage', 'Add and change the services billed at the counter');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.bill.convert'), ('PHARMACIST', 'sales.bill.convert'),
    ('OWNER', 'sales.bill.margin'), ('BRANCH_MANAGER', 'sales.bill.margin'),
    ('OWNER', 'sales.safety.acknowledge'), ('PHARMACIST', 'sales.safety.acknowledge'),
    ('OWNER', 'sales.service.manage'), ('BRANCH_MANAGER', 'sales.service.manage');

-- ---------- the bill ----------
-- The doctor is a snapshot like the customer; a bill made from a prescription keeps the prescription's own doctor.
alter table sales_invoice
    add column doctor_id       uuid,
    add column doctor_name     varchar(200),
    add column place_of_supply char(2) references state (code),
    add column services_total  numeric(18,4) not null default 0,
    add constraint fk_sales_invoice_doctor foreign key (doctor_id, tenant_id) references doctor (id, tenant_id),
    add constraint ck_sales_invoice_doctor check ((doctor_id is null) = (doctor_name is null)),
    add constraint ck_sales_invoice_services check (services_total >= 0);

-- What the customer first asked for, when a lower-price equivalent was given instead (POS-23).
alter table sales_line
    add column converted_from_item_id uuid,
    add column converted_from_name    varchar(200),
    add constraint fk_sales_line_converted foreign key (converted_from_item_id, tenant_id) references item (id, tenant_id),
    add constraint ck_sales_line_converted check ((converted_from_item_id is null) = (converted_from_name is null));

-- INV-18: why an earlier-expiry batch was passed over, on the movement itself.
alter table inventory_movement
    add column reason varchar(200),
    add constraint ck_inventory_movement_reason check (reason is null or length(btrim(reason)) between 1 and 200);

-- ---------- services (POS-26): no stock, own SAC and GST ----------
create table service_item (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    name        varchar(100)  not null,
    sac_code    varchar(6)    not null,
    rate        numeric(18,4) not null,
    gst_rate    numeric(7,4)  not null,
    gst_exempt  boolean       not null default false,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint uq_service_item_tenant_id unique (id, tenant_id),
    constraint ck_service_item_name check (name = btrim(name) and length(name) between 1 and 100 and name !~ '[[:cntrl:]]'),
    constraint ck_service_item_sac check (sac_code ~ '^99[0-9]{4}$'),
    constraint ck_service_item_rate check (rate > 0 and rate < 10000000),
    constraint ck_service_item_gst check (gst_rate between 0 and 100 and (not gst_exempt or gst_rate = 0))
);
create unique index ux_service_item_name on service_item (tenant_id, lower(name));
alter table service_item enable row level security;
create policy tenant_isolation on service_item using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Kept apart from sales_line: a service has no medicine, batch or stock, and is never returned to the shelf.
create table sales_service_line (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    branch_id   uuid          not null,
    invoice_id  uuid          not null,
    line_no     integer       not null,
    service_id  uuid          not null,
    name        varchar(100)  not null,
    sac_code    varchar(6)    not null,
    qty         numeric(18,4) not null,
    rate        numeric(18,4) not null,
    gst_rate    numeric(7,4)  not null,
    gst_exempt  boolean       not null,
    taxable     numeric(18,4) not null,
    cgst        numeric(18,4) not null default 0,
    sgst        numeric(18,4) not null default 0,
    igst        numeric(18,4) not null default 0,
    line_total  numeric(18,4) not null,
    created_at  timestamptz   not null,
    created_by  uuid,
    constraint fk_sales_service_line_invoice foreign key (invoice_id, tenant_id, branch_id)
        references sales_invoice (id, tenant_id, branch_id),
    constraint fk_sales_service_line_service foreign key (service_id, tenant_id) references service_item (id, tenant_id),
    constraint uq_sales_service_line_no unique (invoice_id, line_no),
    constraint ck_sales_service_line check (line_no >= 1 and qty > 0 and rate > 0 and gst_rate >= 0 and taxable >= 0
        and cgst >= 0 and sgst >= 0 and igst >= 0 and line_total >= 0)
);
create index ix_sales_service_line_invoice on sales_service_line (tenant_id, invoice_id);
alter table sales_service_line enable row level security;
create policy tenant_isolation on sales_service_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- safety warnings confirmed on a bill (CMP-13) ----------
-- Names the kind and the medicines only: what the customer is allergic to stays in the encrypted patient profile.
create table sales_safety_ack (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    branch_id       uuid         not null,
    invoice_id      uuid         not null,
    kind            varchar(12)  not null,
    medicines       varchar(500) not null,
    acknowledged_by uuid         not null,
    acknowledged_at timestamptz  not null,
    constraint fk_sales_safety_ack_invoice foreign key (invoice_id, tenant_id, branch_id)
        references sales_invoice (id, tenant_id, branch_id),
    constraint ck_sales_safety_ack_kind check (kind in ('ALLERGY', 'DUPLICATE', 'INTERACTION'))
);
create index ix_sales_safety_ack_invoice on sales_safety_ack (tenant_id, invoice_id);
alter table sales_safety_ack enable row level security;
create policy tenant_isolation on sales_safety_ack using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Drug families an allergy is usually recorded as, with the salts in them (platform data; pharmacist to review).
create table allergy_family (
    family varchar(40)  not null,
    salt   varchar(100) not null,
    primary key (family, salt),
    constraint ck_allergy_family check (family = lower(btrim(family)) and salt = lower(btrim(salt)) and family <> '' and salt <> '')
);
insert into allergy_family (family, salt) values
    ('penicillin', 'amoxicillin'), ('penicillin', 'amoxycillin'), ('penicillin', 'ampicillin'), ('penicillin', 'cloxacillin'),
    ('penicillin', 'dicloxacillin'), ('penicillin', 'flucloxacillin'), ('penicillin', 'piperacillin'),
    ('penicillin', 'benzylpenicillin'), ('penicillin', 'phenoxymethylpenicillin'),
    ('cephalosporin', 'cefixime'), ('cephalosporin', 'cefpodoxime'), ('cephalosporin', 'cefuroxime'),
    ('cephalosporin', 'cefalexin'), ('cephalosporin', 'cephalexin'), ('cephalosporin', 'cefadroxil'),
    ('cephalosporin', 'ceftriaxone'), ('cephalosporin', 'cefdinir'), ('cephalosporin', 'cefaclor'),
    ('sulfa', 'sulfamethoxazole'), ('sulfa', 'sulphamethoxazole'), ('sulfa', 'sulfadiazine'), ('sulfa', 'sulfasalazine'),
    ('sulfa', 'sulfadoxine'),
    ('nsaid', 'ibuprofen'), ('nsaid', 'diclofenac'), ('nsaid', 'aceclofenac'), ('nsaid', 'naproxen'), ('nsaid', 'aspirin'),
    ('nsaid', 'ketorolac'), ('nsaid', 'mefenamic acid'), ('nsaid', 'indomethacin'), ('nsaid', 'piroxicam'),
    ('nsaid', 'etoricoxib'), ('nsaid', 'nimesulide');

-- ---------- drug reference (CAT-21): Indian (INN) name -> the name US labels use ----------
create table drug_name_map (
    inn_name varchar(100) primary key,
    us_name  varchar(100) not null,
    constraint ck_drug_name_map check (inn_name = lower(btrim(inn_name)) and us_name = lower(btrim(us_name))
        and inn_name <> '' and us_name <> '')
);
insert into drug_name_map (inn_name, us_name) values
    ('paracetamol', 'acetaminophen'), ('salbutamol', 'albuterol'), ('levosalbutamol', 'levalbuterol'),
    ('adrenaline', 'epinephrine'), ('noradrenaline', 'norepinephrine'), ('glibenclamide', 'glyburide'),
    ('pethidine', 'meperidine'), ('lignocaine', 'lidocaine'), ('frusemide', 'furosemide'), ('rifampicin', 'rifampin'),
    ('ciclosporin', 'cyclosporine'), ('aciclovir', 'acyclovir'), ('cefalexin', 'cephalexin'),
    ('amoxycillin', 'amoxicillin'), ('isoprenaline', 'isoproterenol'), ('torasemide', 'torsemide'),
    ('glyceryl trinitrate', 'nitroglycerin'), ('beclometasone', 'beclomethasone'), ('hyoscine', 'scopolamine'),
    ('sulphamethoxazole', 'sulfamethoxazole'), ('sulphasalazine', 'sulfasalazine'), ('thyroxine', 'levothyroxine'),
    ('phenobarbitone', 'phenobarbital'), ('oestradiol', 'estradiol'), ('colecalciferol', 'cholecalciferol'),
    ('acetylsalicylic acid', 'aspirin'), ('chlorpheniramine maleate', 'chlorpheniramine'), ('dicycloverine', 'dicyclomine'),
    ('mesalazine', 'mesalamine');
