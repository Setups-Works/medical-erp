-- sales: the wholesale invoice page (/wholesale/invoices/[id], WHS-06, WHS-15, WHS-16, DOC-06).
--  * WHS-16 dispatch details: one row per invoice (order no and date, L.R. no and date, transporter, vehicle, cases, weight). They are facts about the
--    delivery, not about the tax document, so they can be added or corrected after posting (like the L.R. on a challan); each change is audited.
--  * DOC-06 additional charges (freight, insurance, packing, other): entered when the invoice is made, so they are inside the posted totals. GST on them
--    follows the setting `billing.charges_gst` (the rate of the goods: the highest rate on the invoice, a mixed supply; or none). They post to their own ledger.
--  * WHS-15 combined distributor bill: a view over the invoice, its linked posted credit notes (sales return, breakage / expiry return) and its
--    replacement lines (`sales_line.replacement`). Nothing is merged: every credit note keeps its own number.
--  * WHS-06 e-invoice: IRN, acknowledgement and signed QR already have columns (V202612191520); this adds which provider issued them. The IRP call goes through
--    a provider port chosen by the setting `einvoice.provider`; it ships OFF (`einvoice.enabled` false, provider NONE). Builder's rules (RESEARCHED_ANSWERS.md).
insert into lookup_option (list_code, code, label, sort_order) values
    ('invoice_charge_kind', 'FREIGHT', 'Freight', 1),
    ('invoice_charge_kind', 'INSURANCE', 'Insurance', 2),
    ('invoice_charge_kind', 'PACKING', 'Packing', 3),
    ('invoice_charge_kind', 'OTHER', 'Other charges', 4),
    ('charges_gst_mode', 'HIGHEST_LINE_RATE', 'GST at the highest rate on the invoice', 1),
    ('charges_gst_mode', 'NONE', 'No GST on charges', 2),
    ('einvoice_provider', 'NONE', 'Not set up', 1),
    ('einvoice_provider', 'TEST', 'Built-in test provider (makes test IRNs, never real ones)', 2);

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code, pattern) values
    ('billing.charges_gst', 'LIST', 'charges_gst_mode', 'HIGHEST_LINE_RATE', null, null, 20,
     'GST on freight and other charges', 'Charges billed with the goods are taxed like the goods: at the highest rate on the invoice. Choose "No GST" only if your CA says so.', 'BILLING', null),
    ('einvoice.enabled', 'BOOLEAN', null, 'false', null, null, 21,
     'Make e-invoices', 'Turn on only when your turnover needs e-invoicing and the portal connection is set up. Off by default.', 'BILLING', null),
    ('einvoice.threshold_crore', 'INTEGER', null, '5', 1, 1000, 22,
     'E-invoice turnover limit (crore rupees)', 'E-invoicing applies above this yearly turnover (Rs 5 crore from 1 August 2023). Change it if the government changes it.', 'BILLING', null),
    ('einvoice.turnover_crore', 'INTEGER', null, '0', 0, 100000, 23,
     'Your yearly turnover (crore rupees)', 'The highest yearly turnover since 2017-18, to tell whether e-invoicing applies to you.', 'BILLING', null),
    ('einvoice.provider', 'LIST', 'einvoice_provider', 'NONE', null, null, 24,
     'E-invoice provider', 'Who sends invoices to the government portal. Not set up means none can be made.', 'BILLING', null);

alter table sales_invoice
    add column charges_total       numeric(18,4) not null default 0,
    add column charges_gst_total   numeric(18,4) not null default 0,
    add column einvoice_provider   varchar(20),
    add constraint ck_sales_invoice_charges check (charges_total >= 0 and charges_gst_total >= 0);

alter table sales_line add column replacement boolean not null default false;

create table sales_invoice_charge (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    invoice_id  uuid          not null,
    kind        varchar(20)   not null,
    amount      numeric(18,4) not null,
    gst_rate    numeric(7,4)  not null,
    gst_amount  numeric(18,4) not null,
    constraint fk_sales_invoice_charge_invoice foreign key (invoice_id, tenant_id) references sales_invoice (id, tenant_id),
    constraint uq_sales_invoice_charge unique (invoice_id, kind),
    constraint ck_sales_invoice_charge_amount check (amount > 0 and amount < 10000000000 and gst_rate >= 0 and gst_amount >= 0)
);
create index ix_sales_invoice_charge_invoice on sales_invoice_charge (tenant_id, invoice_id);

create table sales_invoice_dispatch (
    invoice_id       uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    order_no         varchar(40),
    order_date       date,
    lr_no            varchar(30),
    lr_date          date,
    transporter_id   uuid,
    transporter_name varchar(200),
    vehicle_no       varchar(15),
    cases            integer,
    weight_kg        numeric(12,3),
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_sales_invoice_dispatch_invoice foreign key (invoice_id, tenant_id) references sales_invoice (id, tenant_id),
    constraint ck_sales_invoice_dispatch_vehicle check (vehicle_no is null or vehicle_no ~ '^[A-Z0-9][A-Z0-9 -]{3,14}$'),
    constraint ck_sales_invoice_dispatch_cases check (cases is null or (cases >= 1 and cases <= 100000)),
    constraint ck_sales_invoice_dispatch_weight check (weight_kg is null or (weight_kg > 0 and weight_kg < 1000000)),
    constraint ck_sales_invoice_dispatch_text check ((order_no is null or (order_no = btrim(order_no) and char_length(order_no) between 1 and 40 and order_no !~ '[[:cntrl:]]'))
        and (lr_no is null or (lr_no = btrim(lr_no) and char_length(lr_no) between 1 and 30 and lr_no !~ '[[:cntrl:]]'))
        and (transporter_name is null or (transporter_name = btrim(transporter_name) and char_length(transporter_name) between 1 and 200 and transporter_name !~ '[[:cntrl:]]')))
);
alter table sales_invoice_charge enable row level security;
create policy tenant_isolation on sales_invoice_charge using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sales_invoice_dispatch enable row level security;
create policy tenant_isolation on sales_invoice_dispatch using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into system_ledger (system_code, name, kind, sort_order, group_code) values
    ('INVOICE_CHARGES', 'Freight and Other Charges Recovered', 'INCOME', 90, 'DIRECT_INCOMES');

insert into permission (code, description) values
    ('sales.invoice.dispatch', 'Add or correct the dispatch details of a posted invoice (order, L.R., transporter, vehicle, cases, weight)'),
    ('sales.invoice.einvoice', 'Make the e-invoice (IRN and QR) of a posted invoice');
insert into role_permission (role, permission_code)
select r.role, 'sales.invoice.dispatch' from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role);
insert into role_permission (role, permission_code)
select r.role, 'sales.invoice.einvoice' from (values ('OWNER'), ('ACCOUNTANT')) as r(role);
