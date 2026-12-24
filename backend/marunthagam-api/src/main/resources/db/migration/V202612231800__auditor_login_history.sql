-- ADM-05 (PAGES.md: /admin/login-history is for OW and AU). V202611291200 said the Auditor role gets audit.log.view once
-- it is seeded; it was seeded by V202612091400.
insert into role_permission (role, permission_code) values ('AUDITOR', 'audit.log.view') on conflict do nothing;
