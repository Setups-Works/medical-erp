-- Permission for the Wholesale dashboard (/dashboard/wholesale, DSH-03). No schema change: it reads posted wholesale
-- rows of sales_invoice. PAGES.md says OW WM, but no wholesale manager role exists yet, so only the owner has it.
insert into permission (code, description) values
    ('sales.wholesale.view', 'See the wholesale dashboard');

insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.wholesale.view');
