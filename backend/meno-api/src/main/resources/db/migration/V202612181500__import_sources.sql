-- imports: files exported from other pharmacy software (PLT-26, Hub #1286 / #1287, /onboarding/data).
-- A source is a list of extra header names per import type and column: the header of the person's old software is
-- matched to our column, the rest of the import (dry run, review, approve) is unchanged.
--
-- Reference data, shared by every business (like setting_definition): no tenant_id, no RLS, written by migrations only.
-- ⚠ The header names are the builder's best reading of what each product exports: none of the five publishes its export
-- columns (docs/compliance/RESEARCHED_ANSWERS.md R-58, confidence C), so the whole feature ships OFF behind the
-- tenant setting imports.sources_enabled until Prakalya has checked them against real exports.
create table import_source (
    code        varchar(20)  primary key,
    label       varchar(60)  not null,
    sort_order  integer      not null,
    confidence  char(1)      not null,
    constraint ck_import_source_code check (code ~ '^[a-z][a-z0-9_]{1,19}$'),
    constraint ck_import_source_label check (length(btrim(label)) between 1 and 60),
    constraint ck_import_source_confidence check (confidence in ('A', 'B', 'C'))
);

create table import_source_alias (
    source_code  varchar(20)  not null references import_source (code),
    import_type  varchar(30)  not null,
    column_key   varchar(40)  not null,
    alias        varchar(80)  not null,
    primary key (source_code, import_type, alias),
    constraint ck_import_source_alias_type check (import_type ~ '^[a-z][a-z0-9_]{1,29}$'),
    constraint ck_import_source_alias_key check (column_key ~ '^[A-Za-z][A-Za-z0-9]{0,39}$'),
    constraint ck_import_source_alias_text check (length(btrim(alias)) between 1 and 80)
);

alter table import_job
    add column source varchar(20) references import_source (code);

insert into lookup_option (list_code, code, label, sort_order) values
    ('setting_group', 'IMPORTS', 'Data import', 4);

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code, pattern) values
    ('imports.sources_enabled', 'BOOLEAN', null, 'false', null, null, 10,
     'Import files from other pharmacy software',
     'Lets the Import centre read column names used by Marg, Tally, Busy, Vyapar and GoFrugal exports. The names are not confirmed against real exports yet: check the dry run before approving.',
     'IMPORTS', null);

insert into import_source (code, label, sort_order, confidence) values
    ('marg', 'Marg ERP', 1, 'C'),
    ('tally', 'TallyPrime', 2, 'C'),
    ('busy', 'BUSY', 3, 'C'),
    ('vyapar', 'Vyapar', 4, 'C'),
    ('gofrugal', 'GoFrugal', 5, 'C');

insert into import_source_alias (source_code, import_type, column_key, alias) values
    -- Marg ERP
    ('marg', 'items', 'name', 'Item Name'), ('marg', 'items', 'name', 'Product Name'),
    ('marg', 'items', 'code', 'Item Code'), ('marg', 'items', 'code', 'Product Code'),
    ('marg', 'items', 'manufacturerName', 'Company'), ('marg', 'items', 'manufacturerName', 'Company Name'),
    ('marg', 'items', 'genericName', 'Salt Name'), ('marg', 'items', 'genericName', 'Salt'),
    ('marg', 'items', 'packLabel', 'Pack'), ('marg', 'items', 'packLabel', 'Packing'),
    ('marg', 'items', 'hsnCode', 'HSN'), ('marg', 'items', 'hsnCode', 'HSN/SAC'),
    ('marg', 'items', 'schedule', 'Drug Schedule'),
    ('marg', 'suppliers', 'name', 'Party Name'), ('marg', 'suppliers', 'name', 'Name'),
    ('marg', 'suppliers', 'gstin', 'GST No'), ('marg', 'suppliers', 'gstin', 'GST Number'),
    ('marg', 'suppliers', 'phone', 'Mobile'), ('marg', 'suppliers', 'phone', 'Phone No'),
    ('marg', 'customers', 'name', 'Party Name'), ('marg', 'customers', 'name', 'Name'),
    ('marg', 'customers', 'gstin', 'GST No'), ('marg', 'customers', 'gstin', 'GST Number'),
    ('marg', 'customers', 'phone', 'Mobile'), ('marg', 'customers', 'phone', 'Phone No'),
    ('marg', 'opening_stock', 'itemCode', 'Item Code'), ('marg', 'opening_stock', 'batchNo', 'Batch'),
    ('marg', 'opening_stock', 'expiry', 'Exp'), ('marg', 'opening_stock', 'expiry', 'Expiry Date'),
    ('marg', 'opening_stock', 'quantity', 'Qty'), ('marg', 'opening_stock', 'quantity', 'Closing Stock'),
    ('marg', 'opening_stock', 'purchaseRate', 'Pur Rate'), ('marg', 'opening_stock', 'purchaseRate', 'Purchase Rate'),
    -- TallyPrime
    ('tally', 'items', 'name', 'Stock Item Name'), ('tally', 'items', 'name', 'Name'),
    ('tally', 'items', 'hsnCode', 'HSN/SAC'), ('tally', 'items', 'hsnCode', 'HSN Code'),
    ('tally', 'suppliers', 'name', 'Ledger Name'), ('tally', 'suppliers', 'name', 'Name'),
    ('tally', 'suppliers', 'gstin', 'GSTIN/UIN'), ('tally', 'suppliers', 'gstin', 'GST Registration Number'),
    ('tally', 'suppliers', 'phone', 'Phone No'), ('tally', 'suppliers', 'phone', 'Mobile No'),
    ('tally', 'customers', 'name', 'Ledger Name'), ('tally', 'customers', 'name', 'Name'),
    ('tally', 'customers', 'gstin', 'GSTIN/UIN'), ('tally', 'customers', 'gstin', 'GST Registration Number'),
    ('tally', 'customers', 'phone', 'Phone No'), ('tally', 'customers', 'phone', 'Mobile No'),
    ('tally', 'opening_balances', 'name', 'Ledger Name'), ('tally', 'opening_balances', 'name', 'Name'),
    ('tally', 'opening_balances', 'amount', 'Opening Balance'),
    ('tally', 'opening_balances', 'side', 'Dr/Cr'), ('tally', 'opening_balances', 'side', 'Opening Balance Type'),
    -- BUSY
    ('busy', 'items', 'name', 'Item Name'), ('busy', 'items', 'printName', 'Print Name'),
    ('busy', 'items', 'code', 'Alias'), ('busy', 'items', 'hsnCode', 'HSN Code'), ('busy', 'items', 'hsnCode', 'HSN/SAC Code'),
    ('busy', 'suppliers', 'name', 'Party Name'), ('busy', 'suppliers', 'name', 'Name'),
    ('busy', 'suppliers', 'gstin', 'GSTIN'), ('busy', 'suppliers', 'phone', 'Mobile'), ('busy', 'suppliers', 'phone', 'Phone'),
    ('busy', 'customers', 'name', 'Party Name'), ('busy', 'customers', 'name', 'Name'),
    ('busy', 'customers', 'gstin', 'GSTIN'), ('busy', 'customers', 'phone', 'Mobile'), ('busy', 'customers', 'phone', 'Phone'),
    ('busy', 'opening_balances', 'name', 'Party Name'), ('busy', 'opening_balances', 'amount', 'Opening Balance'),
    ('busy', 'opening_balances', 'side', 'Dr/Cr'),
    -- Vyapar
    ('vyapar', 'items', 'name', 'Item name'), ('vyapar', 'items', 'code', 'Item code'),
    ('vyapar', 'items', 'hsnCode', 'HSN'), ('vyapar', 'items', 'hsnCode', 'HSN code'),
    ('vyapar', 'items', 'brand', 'Brand'),
    ('vyapar', 'suppliers', 'name', 'Party name'), ('vyapar', 'suppliers', 'gstin', 'GSTIN'),
    ('vyapar', 'suppliers', 'phone', 'Phone number'), ('vyapar', 'suppliers', 'phone', 'Phone no'),
    ('vyapar', 'customers', 'name', 'Party name'), ('vyapar', 'customers', 'gstin', 'GSTIN'),
    ('vyapar', 'customers', 'phone', 'Phone number'), ('vyapar', 'customers', 'phone', 'Phone no'),
    ('vyapar', 'opening_balances', 'name', 'Party name'), ('vyapar', 'opening_balances', 'amount', 'Opening balance'),
    -- GoFrugal
    ('gofrugal', 'items', 'name', 'Item Name'), ('gofrugal', 'items', 'code', 'Item Code'),
    ('gofrugal', 'items', 'brand', 'Brand'), ('gofrugal', 'items', 'hsnCode', 'HSN Code'),
    ('gofrugal', 'suppliers', 'name', 'Supplier Name'), ('gofrugal', 'suppliers', 'gstin', 'GST No'),
    ('gofrugal', 'suppliers', 'gstin', 'GSTIN'), ('gofrugal', 'suppliers', 'phone', 'Mobile No'),
    ('gofrugal', 'customers', 'name', 'Customer Name'), ('gofrugal', 'customers', 'gstin', 'GST No'),
    ('gofrugal', 'customers', 'gstin', 'GSTIN'), ('gofrugal', 'customers', 'phone', 'Mobile No'),
    ('gofrugal', 'opening_stock', 'itemCode', 'Item Code'), ('gofrugal', 'opening_stock', 'batchNo', 'Batch No'),
    ('gofrugal', 'opening_stock', 'expiry', 'Expiry Date'), ('gofrugal', 'opening_stock', 'quantity', 'Qty'),
    ('gofrugal', 'opening_stock', 'quantity', 'Stock');
