-- Company profile (/admin/company, Hub BE #1284): the business's own name, business profile and the main firm's
-- legal name, address and contact, changed after set-up. No new table: it edits tenant and the primary company.
-- ⚠ Who may see and change it (OWNER only, PAGES.md "OW") is this task's own choice; Prakalya (BA) to confirm.

insert into permission (code, description) values
    ('tenancy.company.view', 'See the company profile (business details)'),
    ('tenancy.company.manage', 'Change the company profile (business name, address, contact)');

insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.company.view'),
    ('OWNER', 'tenancy.company.manage');

-- The business name is shown on every screen and document: never blank, never absurdly long. NOT VALID so old rows
-- are not rescanned; every new or changed row is checked.
alter table tenant add constraint ck_tenant_name check (length(btrim(name)) between 1 and 200) not valid;
