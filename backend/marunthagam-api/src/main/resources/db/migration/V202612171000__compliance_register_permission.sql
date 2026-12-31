-- Schedule H / H1 register page (CMP-01, RPT-09). PAGES.md lists OW PH AU; the AUDITOR role exists since the
-- prescription vault migration. The register shows patient names and addresses, so it is a view of restricted data:
-- every read still needs an access purpose and is logged. Which roles hold it is a tenant choice in Roles.
insert into permission (code, description) values
    ('compliance.register.view', 'See the Schedule H / H1 register built from prescriptions');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.register.view'),
    ('PHARMACIST', 'compliance.register.view'),
    ('AUDITOR', 'compliance.register.view');
