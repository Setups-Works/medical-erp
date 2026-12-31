-- ACX-12: the auditor reads the cash-flow statement like the other final accounts.
insert into role_permission (role, permission_code) values ('AUDITOR', 'reporting.cashflow.view') on conflict do nothing;
