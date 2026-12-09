-- Permission for the HSN summary (/gst/hsn-summary, GST-02, P4): a read-only GST report over posted sales invoices.
-- No schema change. PAGES.md: roles OW AC (owner, accountant). The permission module 'taxation' exists since
-- V202612021100; reading the report needs this code, not taxation.settings.manage (which sets up the rates).
insert into permission (code, description) values
    ('taxation.report.view', 'See GST reports');

insert into role_permission (role, permission_code) values
    ('OWNER', 'taxation.report.view'),
    ('ACCOUNTANT', 'taxation.report.view');
