-- compliance: Restricted medicine alerts (/compliance/alerts, CMP-09). A read-only view of what counter billing will warn
-- about for each restricted medicine, built from what the pharmacy recorded in Drug classification (schedule_rule) and the
-- banned / recalled list. No new table and no seeded rule: an unrecorded choice shows "Not confirmed yet".
-- Access: new permission compliance.alerts.view for the page's roles (OW PH BM).

insert into permission (code, description) values
    ('compliance.alerts.view', 'See which warnings and steps apply to restricted medicines at billing');

insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.alerts.view'),
    ('PHARMACIST', 'compliance.alerts.view'),
    ('BRANCH_MANAGER', 'compliance.alerts.view');
