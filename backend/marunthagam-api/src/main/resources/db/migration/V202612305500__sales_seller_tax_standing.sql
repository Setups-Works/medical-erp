-- GST-07 / R-14 / R-53: whether a firm may collect GST follows its registration type, as data (the sales side of
-- party_registration_type.can_charge_tax). A composition dealer issues a bill of supply that carries this statement;
-- an unregistered firm collects no tax either and has no statement to print.
alter table registration_type_rule
    add column can_charge_tax boolean not null default true,
    add column bill_statement varchar(200);
update registration_type_rule set can_charge_tax = false where code in ('COMPOSITION', 'UNREGISTERED');
update registration_type_rule set bill_statement = 'Composition taxable person, not eligible to collect tax on supplies'
 where code = 'COMPOSITION';

-- An unregistered firm's bill carries no tax without being under the composition scheme.
alter table sales_invoice drop constraint ck_sales_invoice_composition;
alter table sales_invoice add constraint ck_sales_invoice_composition check (not composition_scheme or bill_of_supply);
