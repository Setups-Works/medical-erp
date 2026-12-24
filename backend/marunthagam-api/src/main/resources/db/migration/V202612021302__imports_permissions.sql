-- imports: permissions of the Import centre (ADR-0014, PAGES.md: /admin/imports is for OW IM).
--   * imports.job.view   see the import jobs, their rows and error files
--   * imports.job.manage upload a file, approve, re-run and discard a job
-- On top of these, each import type needs its own permission to upload or approve (the handler says which: items
-- need catalog.item.manage), so a person never creates records they could not create by hand.
--
-- Builder's choice, Prakalya to confirm: OWNER, ADMIN and INVENTORY_MANAGER get both; ADMIN is the temporary
-- sign-in role of the first release (V202611271600) and has no item permission, so it sees jobs but cannot import
-- medicines until the roles page gives it catalog.item.manage.
insert into permission_module (code, label, sort_order) values ('imports', 'Data import', 6);

insert into permission (code, description) values
    ('imports.job.view', 'See the data import jobs and their errors'),
    ('imports.job.manage', 'Upload, approve, re-run and discard data imports');

insert into role_permission (role, permission_code) values
    ('OWNER', 'imports.job.view'),
    ('ADMIN', 'imports.job.view'),
    ('INVENTORY_MANAGER', 'imports.job.view'),
    ('OWNER', 'imports.job.manage'),
    ('ADMIN', 'imports.job.manage'),
    ('INVENTORY_MANAGER', 'imports.job.manage');
