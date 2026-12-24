-- reporting: download of the grouped outstanding report (RPT-17). Held by exactly the roles that may see outstanding
-- balances (party.outstanding.view). No schema change.
insert into permission (code, description) values
    ('reporting.outstanding.export', 'Download the grouped outstanding report as a file');

insert into role_permission (role, permission_code)
    select role, 'reporting.outstanding.export' from role_permission where permission_code = 'party.outstanding.view';
