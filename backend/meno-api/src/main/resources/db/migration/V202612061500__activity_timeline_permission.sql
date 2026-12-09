-- Permission for the Activity timeline (/activity, DSH-07). No schema change: it reads audit_log.
-- PAGES.md: /activity is for OW BM AU. It shows one-line summaries only, so it is a separate, lighter permission than
-- audit.log.view (which also shows before / after values). Auditor is not a seeded role yet; it gets this permission
-- when the role is created. Branch managers get it as the page lists them, but audit rows record no branch, so they
-- see the whole business's activity until a branch is recorded (builder's rule, Prakalya to confirm).
insert into permission (code, description) values
    ('audit.activity.view', 'See the activity timeline');

insert into role_permission (role, permission_code) values
    ('OWNER', 'audit.activity.view'),
    ('BRANCH_MANAGER', 'audit.activity.view');
