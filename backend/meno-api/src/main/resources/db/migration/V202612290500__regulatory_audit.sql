-- CMP-11: who may open the compliance activity log and the inspection pack.
insert into permission (code, description) values ('compliance.audit.view', 'Open the compliance activity log and inspection pack');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.audit.view'), ('ADMIN', 'compliance.audit.view'), ('AUDITOR', 'compliance.audit.view');
