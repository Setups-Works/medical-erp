-- PTY-09: who may send refill reminders.
insert into permission (code, description) values ('crm.refill.manage', 'See refills due and send reminders');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.refill.manage'), ('BRANCH_MANAGER', 'crm.refill.manage'), ('PHARMACIST', 'crm.refill.manage');
