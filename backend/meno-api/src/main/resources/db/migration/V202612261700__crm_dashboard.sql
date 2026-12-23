-- CRM-03: who may open the CRM dashboard.
insert into permission (code, description) values ('crm.dashboard.view', 'See the CRM dashboard');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.dashboard.view'), ('BRANCH_MANAGER', 'crm.dashboard.view');
