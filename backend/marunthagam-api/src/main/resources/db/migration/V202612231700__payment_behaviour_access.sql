-- reporting: the customer payment behaviour report (RPT-19). Figures come from posted bills and receipt allocations; no
-- schema change.
insert into permission (code, description) values
    ('reporting.paybehaviour.view', 'See how promptly customers pay'),
    ('reporting.paybehaviour.export', 'Download the payment behaviour report as a file');

-- The page is also for the wholesale manager; there is no such role yet, so the owner grants it when there is.
insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.paybehaviour.view'), ('ACCOUNTANT', 'reporting.paybehaviour.view'),
    ('OWNER', 'reporting.paybehaviour.export'), ('ACCOUNTANT', 'reporting.paybehaviour.export');
