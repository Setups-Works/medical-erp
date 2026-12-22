-- ADM-14: the data health page (PAGES.md: OW and AC).
insert into permission (code, description) values ('audit.datahealth.view', 'Run the data health checks');

insert into role_permission (role, permission_code) values
    ('OWNER', 'audit.datahealth.view'),
    ('ACCOUNTANT', 'audit.datahealth.view');
