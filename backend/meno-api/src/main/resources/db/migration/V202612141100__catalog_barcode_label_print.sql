-- Barcode label printing (INV-15, /masters/barcodes): who may open the label print screen and read its options.
-- PAGES.md: /masters/barcodes is for OW IM. Printing reads data and writes nothing, so there is no table here.
insert into permission (code, description) values
    ('catalog.barcode.print', 'Print barcode labels for loose and repacked medicines');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.barcode.print'),
    ('INVENTORY_MANAGER', 'catalog.barcode.print');
