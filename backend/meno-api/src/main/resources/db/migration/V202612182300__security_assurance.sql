-- platform: security assurance (PLT-44, SEC-07; /platform/security).
--
-- MENO-wide, not tenant-owned: findings, incidents, certifications, per-release ASVS reviews, detection rules and
-- alerts belong to the platform, so every table is readable and writable only in the platform realm (RLS). The one
-- exception is security_event: any request may append a row (system context), but only staff read them. Limits and
-- clocks are rows, not code (R-24 CERT-In directions, confidence B, awaiting @prakalya: 6 hours to report, 180 days
-- of logs in India; patch SLAs from SECURITY.md control 21: critical 7 days, high 30 days; medium and low are the
-- builder's numbers).

create table security_setting (
    code        varchar(40)  primary key,
    label       varchar(120) not null,
    int_value   int          not null,
    unit        varchar(20)  not null,
    updated_at  timestamptz  not null default now(),
    updated_by  uuid,
    version     bigint       not null default 1,
    constraint ck_security_setting_code check (code ~ '^[a-z][a-z0-9_]{2,39}$'),
    constraint ck_security_setting_value check (int_value between 1 and 3650)
);
insert into security_setting (code, label, int_value, unit) values
    ('certin_report_hours',     'Hours to report a CERT-In incident after noticing it (R-24)',        6,   'hours'),
    ('log_retention_days',      'Days of ICT logs kept, in India (R-24, at least)',                   180, 'days'),
    ('security_event_keep_days','Days a security event row is kept before it is purged',              365, 'days'),
    ('vapt_interval_days',     'Days between VAPT rounds by a CERT-In empanelled auditor',           365, 'days');

create table security_severity (
    code        varchar(10) primary key,
    label       varchar(30) not null,
    patch_days  int         not null,
    sort_order  int         not null unique,
    constraint ck_security_severity_days check (patch_days between 1 and 730)
);
insert into security_severity (code, label, patch_days, sort_order) values
    ('CRITICAL', 'Critical', 7,   10),
    ('HIGH',     'High',     30,  20),
    ('MEDIUM',   'Medium',   90,  30),
    ('LOW',      'Low',      180, 40);

create table security_finding_source (
    code        varchar(20) primary key,
    label       varchar(60) not null,
    sort_order  int         not null unique
);
insert into security_finding_source (code, label, sort_order) values
    ('VAPT',       'VAPT by a CERT-In empanelled auditor', 10),
    ('DEPENDENCY', 'Dependency scan',                      20),
    ('CONTAINER',  'Container scan',                       30),
    ('SAST',       'Code scan (SAST)',                     40),
    ('DAST',       'Running-app scan (DAST)',              50),
    ('IAC',        'Infrastructure-as-code scan',          60),
    ('INTERNAL',   'Internal review or bug report',        70);

create table security_finding (
    id           uuid         primary key,
    source       varchar(20)  not null references security_finding_source (code),
    severity     varchar(10)  not null references security_severity (code),
    title        varchar(160) not null,
    detail       varchar(1000) not null default '',
    reference    varchar(200) not null default '',
    status       varchar(12)  not null default 'OPEN',
    found_on     date         not null,
    due_on       date         not null,
    resolved_on  date,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null default 1,
    constraint ck_security_finding_status check (status in ('OPEN', 'IN_PROGRESS', 'FIXED', 'ACCEPTED_RISK')),
    constraint ck_security_finding_title check (length(btrim(title)) > 0),
    constraint ck_security_finding_due check (due_on >= found_on),
    constraint ck_security_finding_resolved check ((status in ('FIXED', 'ACCEPTED_RISK')) = (resolved_on is not null)),
    constraint ck_security_finding_resolved_after check (resolved_on is null or resolved_on >= found_on)
);
create index ix_security_finding_status on security_finding (status, due_on);

create table security_incident (
    id                  uuid          primary key,
    title               varchar(160)  not null,
    summary             varchar(1000) not null default '',
    severity            varchar(10)   not null references security_severity (code),
    status              varchar(10)   not null default 'OPEN',
    detected_at         timestamptz   not null,
    certin_reportable   boolean       not null default false,
    certin_due_at       timestamptz,
    certin_reported_at  timestamptz,
    certin_reference    varchar(100),
    resolved_at         timestamptz,
    created_at          timestamptz   not null,
    created_by          uuid,
    updated_at          timestamptz   not null,
    updated_by          uuid,
    version             bigint        not null default 1,
    constraint ck_security_incident_status check (status in ('OPEN', 'CONTAINED', 'RESOLVED')),
    constraint ck_security_incident_title check (length(btrim(title)) > 0),
    constraint ck_security_incident_clock check ((certin_reportable) = (certin_due_at is not null)),
    constraint ck_security_incident_report check (certin_reported_at is null or certin_reportable),
    constraint ck_security_incident_resolved check ((status = 'RESOLVED') = (resolved_at is not null))
);
create index ix_security_incident_status on security_incident (status, detected_at desc);

create table security_certification (
    code        varchar(20)   primary key,
    label       varchar(120)  not null,
    status      varchar(12)   not null default 'NOT_STARTED',
    target_on   date,
    last_on     date,
    note        varchar(500)  not null default '',
    sort_order  int           not null unique,
    updated_at  timestamptz   not null default now(),
    updated_by  uuid,
    version     bigint        not null default 1,
    constraint ck_security_certification_status check (status in ('NOT_STARTED', 'IN_PROGRESS', 'READY', 'CERTIFIED'))
);
insert into security_certification (code, label, status, note, sort_order) values
    ('ISO27001', 'ISO 27001 readiness (certification audit when the first enterprise customer requires it, R-43)',
        'NOT_STARTED', 'Policies, risk register and control evidence; SECURITY.md maps each control to Annex A.', 10),
    ('VAPT',     'VAPT by a CERT-In empanelled auditor (before the Standard tier)',
        'NOT_STARTED', 'Findings go in the register above; the next round is due one VAPT interval after the last.', 20),
    ('ASVS_L2',  'OWASP ASVS Level 2, checked for every release',
        'IN_PROGRESS', 'One review per release below; a release passes when no chapter is Pending or Failed.', 30);

create table security_control (
    code        varchar(40)   primary key,
    area        varchar(20)   not null,
    label       varchar(200)  not null,
    status      varchar(14)   not null,
    evidence    varchar(300)  not null default '',
    sort_order  int           not null unique,
    updated_at  timestamptz   not null default now(),
    updated_by  uuid,
    version     bigint        not null default 1,
    constraint ck_security_control_area check (area in ('SUPPLY_CHAIN', 'EDGE', 'SDLC')),
    constraint ck_security_control_status check (status in ('IN_PLACE', 'PARTIAL', 'NOT_YET', 'NOT_APPLICABLE'))
);
insert into security_control (code, area, label, status, evidence, sort_order) values
    ('pinned_dependencies', 'SUPPLY_CHAIN', 'Actions pinned to a commit, base images to a digest, lockfiles frozen', 'IN_PLACE', 'check-supply-chain guard in CI; docs/security/SUPPLY_CHAIN.md', 10),
    ('sbom', 'SUPPLY_CHAIN', 'CycloneDX SBOM per build (image, source tree, jar)', 'PARTIAL', 'ci.yml, deploy-api.yml; desktop installers not yet', 20),
    ('provenance', 'SUPPLY_CHAIN', 'Signed build provenance (SLSA level 2), verified before deploy', 'IN_PLACE', 'deploy-api.yml, desktop-release.yml', 30),
    ('signed_images', 'SUPPLY_CHAIN', 'Signed container images', 'NOT_APPLICABLE', 'No image is published (jar on App Service, ADR-0018); sign with cosign when one is', 40),
    ('protected_branches', 'SUPPLY_CHAIN', 'Protected branches with required reviews', 'NOT_YET', 'Ruleset file ready in .github/rulesets; a repository admin must import it', 50),
    ('waf', 'EDGE', 'WAF rules in front of the API', 'IN_PLACE', 'WAF policy in infrastructure/azure (SEC-10)', 60),
    ('rate_limits', 'EDGE', 'Rate limits per IP, user and tenant; request size limits', 'IN_PLACE', 'RateLimitFilter, AuthenticatedRateLimitFilter, RequestSizeFilter', 70),
    ('cors', 'EDGE', 'CORS locked to the web and desktop origins', 'IN_PLACE', 'The API sends no CORS headers (same origin behind nginx); security-headers.conf in infrastructure/nginx', 80),
    ('bot_checks', 'EDGE', 'Bot checks on public endpoints', 'PARTIAL', 'Per-IP limits on sign-up and sign-in; no challenge page yet', 90),
    ('abuse_alerts', 'EDGE', 'Abuse alerts', 'IN_PLACE', 'Azure alert rules in bicep; detection rules on this page', 100),
    ('threat_model', 'SDLC', 'Threat-model review per epic; abuse-case tests from THREAT_MODEL.md section 5', 'IN_PLACE', 'docs/security/THREAT_MODEL.md; AgentGuardsTest', 110),
    ('sast', 'SDLC', 'CodeQL static analysis on every pull request', 'IN_PLACE', '.github/workflows/codeql.yml', 120),
    ('dast', 'SDLC', 'ZAP scan of the running API', 'PARTIAL', 'Weekly ZAP API scan in dast.yml; not a required check', 130),
    ('secret_scan', 'SDLC', 'Secret scanning', 'IN_PLACE', 'gitleaks in ci.yml (SEC-04)', 140),
    ('iac_scan', 'SDLC', 'Infrastructure-as-code scanning', 'PARTIAL', 'Trivy config scan of infrastructure/ in ci.yml; reported, not blocking yet', 150),
    ('security_signoff', 'SDLC', 'Security sign-off for auth, money, sync and file pull requests', 'IN_PLACE', 'CODEOWNERS', 160);

-- ASVS 4.0 chapters (the 14 verification areas); a release review has one check per chapter.
create table asvs_chapter (
    code        varchar(4)   primary key,
    label       varchar(80)  not null,
    sort_order  int          not null unique
);
insert into asvs_chapter (code, label, sort_order) values
    ('V1',  'Architecture, design and threat modelling', 1),
    ('V2',  'Authentication', 2),
    ('V3',  'Session management', 3),
    ('V4',  'Access control', 4),
    ('V5',  'Validation, sanitization and encoding', 5),
    ('V6',  'Stored cryptography', 6),
    ('V7',  'Error handling and logging', 7),
    ('V8',  'Data protection', 8),
    ('V9',  'Communication', 9),
    ('V10', 'Malicious code', 10),
    ('V11', 'Business logic', 11),
    ('V12', 'Files and resources', 12),
    ('V13', 'API and web service', 13),
    ('V14', 'Configuration', 14);

create table security_release_review (
    id             uuid         primary key,
    release_label  varchar(40)  not null,
    created_at     timestamptz  not null,
    created_by     uuid,
    updated_at     timestamptz  not null,
    updated_by     uuid,
    version        bigint       not null default 1,
    constraint uq_security_release_review unique (release_label),
    constraint ck_security_release_review_label check (release_label ~ '^[A-Za-z0-9][A-Za-z0-9._-]{0,39}$')
);

create table security_release_check (
    review_id    uuid        not null references security_release_review (id),
    chapter      varchar(4)  not null references asvs_chapter (code),
    result       varchar(14) not null default 'PENDING',
    note         varchar(500) not null default '',
    checked_at   timestamptz,
    checked_by   uuid,
    primary key (review_id, chapter),
    constraint ck_security_release_check_result check (result in ('PENDING', 'PASS', 'FAIL', 'NOT_APPLICABLE')),
    constraint ck_security_release_check_note check (result <> 'FAIL' or length(btrim(note)) > 0),
    constraint ck_security_release_check_done check ((result = 'PENDING') = (checked_at is null))
);

-- SEC-07: a rule is data. Source EVENT reads security_event rows of one type; source AUDIT reads audit_log rows of
-- the listed actions (through security_audit_hits below). It fires when one subject (IP, user or business) reaches
-- the threshold inside the window; measure DISTINCT_IP counts the different IPs one user signed in from (no geo
-- database, so "impossible travel" is "several networks inside a short window", the builder's rule).
create table security_detection_rule (
    code             varchar(30)  primary key,
    label            varchar(80)  not null,
    description      varchar(300) not null,
    source           varchar(5)   not null,
    match            varchar(200) not null,
    measure          varchar(11)  not null default 'COUNT',
    group_by         varchar(6)   not null,
    threshold        int          not null,
    window_minutes   int          not null,
    outside_from     int,
    outside_to       int,
    severity         varchar(10)  not null references security_severity (code),
    enabled          boolean      not null default true,
    sort_order       int          not null unique,
    updated_at       timestamptz  not null default now(),
    updated_by       uuid,
    version          bigint       not null default 1,
    constraint ck_security_rule_source check (source in ('EVENT', 'AUDIT')),
    constraint ck_security_rule_measure check (measure in ('COUNT', 'DISTINCT_IP')),
    constraint ck_security_rule_group check (group_by in ('IP', 'USER', 'TENANT')),
    constraint ck_security_rule_threshold check (threshold between 1 and 100000),
    constraint ck_security_rule_window check (window_minutes between 1 and 10080),
    constraint ck_security_rule_hours check ((outside_from is null) = (outside_to is null)
        and (outside_from is null or (outside_from between 0 and 23 and outside_to between 0 and 24))),
    constraint ck_security_rule_distinct check (measure = 'COUNT' or (source = 'AUDIT' and group_by = 'USER'))
);
insert into security_detection_rule (code, label, description, source, match, measure, group_by, threshold, window_minutes,
                                     outside_from, outside_to, severity, sort_order) values
    ('BRUTE_FORCE', 'Brute force', 'Many failed sign-ins from one IP address.', 'EVENT', 'LOGIN_FAILED', 'COUNT', 'IP', 10, 10, null, null, 'HIGH', 10),
    ('TOKEN_REUSE', 'Token reuse', 'A rotated refresh token came back (a stolen session).', 'EVENT', 'TOKEN_REUSE', 'COUNT', 'USER', 1, 60, null, null, 'HIGH', 20),
    ('IMPOSSIBLE_TRAVEL', 'Impossible travel', 'One person signed in from several networks within a short time.', 'AUDIT', 'SIGN_IN', 'DISTINCT_IP', 'USER', 3, 30, null, null, 'MEDIUM', 30),
    ('MASS_EXPORT', 'Mass export', 'One person downloaded many exports within an hour.', 'AUDIT', 'EXPORT', 'COUNT', 'USER', 20, 60, null, null, 'HIGH', 40),
    ('CROSS_TENANT_ATTEMPT', 'Cross-tenant attempt', 'A token of one realm used on the other realm''s endpoints.', 'EVENT', 'CROSS_REALM', 'COUNT', 'USER', 3, 15, null, null, 'CRITICAL', 50),
    ('ADMIN_OUTSIDE_HOURS', 'Admin outside hours', 'Access, role or removal changes between 22:00 and 06:00 India time.', 'AUDIT', 'GRANT,REVOKE,DEACTIVATE,DELETE,RESET', 'COUNT', 'USER', 1, 60, 6, 22, 'MEDIUM', 60);

create table security_event (
    id         uuid         primary key,
    at         timestamptz  not null,
    kind       varchar(30)  not null,
    tenant_id  uuid,
    user_id    uuid,
    ip         varchar(45),
    detail     varchar(200) not null default '',
    constraint ck_security_event_kind check (kind ~ '^[A-Z][A-Z_]{1,29}$')
);
create index ix_security_event_kind_at on security_event (kind, at desc);
create index ix_security_event_at on security_event (at);

create table security_alert (
    id          uuid          primary key,
    rule_code   varchar(30)   not null references security_detection_rule (code),
    severity    varchar(10)   not null references security_severity (code),
    at          timestamptz   not null,
    subject     varchar(100)  not null,
    tenant_id   uuid,
    hits        int           not null,
    detail      varchar(300)  not null,
    status      varchar(12)   not null default 'OPEN',
    handled_at  timestamptz,
    handled_by  uuid,
    version     bigint        not null default 1,
    constraint ck_security_alert_status check (status in ('OPEN', 'ACKNOWLEDGED', 'RESOLVED')),
    constraint ck_security_alert_handled check ((status = 'OPEN') = (handled_at is null))
);
create index ix_security_alert_status on security_alert (status, at desc);
create index ix_security_alert_rule on security_alert (rule_code, subject, at desc);

-- The detection job reads audit counts across businesses. Counts only (no summaries, no before/after), and it answers
-- nothing outside the platform realm or the system context.
create or replace function security_audit_hits(p_actions text[], p_since timestamptz, p_from int, p_to int)
    returns table (tenant_id uuid, user_id uuid, hits bigint, ips bigint, last_ip varchar, last_at timestamptz)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select a.tenant_id, a.user_id, count(*), count(distinct a.ip), (array_agg(a.ip order by a.at desc))[1], max(a.at)
      from audit_log a
     where (app_platform() or app_rls_bypass())
       and a.user_id is not null
       and a.action = any (p_actions)
       and a.at >= p_since
       and (p_from is null
            or extract(hour from a.at at time zone 'Asia/Kolkata') < p_from
            or extract(hour from a.at at time zone 'Asia/Kolkata') >= p_to)
     group by a.tenant_id, a.user_id
$$;

-- Row level security: staff only.
alter table security_setting enable row level security;
create policy platform_only on security_setting using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_severity enable row level security;
create policy read_all on security_severity for select using (true);
create policy platform_write on security_severity for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_finding_source enable row level security;
create policy read_all on security_finding_source for select using (true);
create policy platform_write on security_finding_source for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table asvs_chapter enable row level security;
create policy read_all on asvs_chapter for select using (true);
create policy platform_write on asvs_chapter for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_finding enable row level security;
create policy platform_only on security_finding using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_incident enable row level security;
create policy platform_only on security_incident using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_certification enable row level security;
create policy platform_only on security_certification using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_control enable row level security;
create policy platform_only on security_control using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_release_review enable row level security;
create policy platform_only on security_release_review using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_release_check enable row level security;
create policy platform_only on security_release_check using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_detection_rule enable row level security;
create policy platform_only on security_detection_rule using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_alert enable row level security;
create policy platform_only on security_alert using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table security_event enable row level security;
create policy platform_only on security_event using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

insert into platform_permission (code, label, sort_order) values
    ('platform.security.view',   'See security findings, incidents, alerts and certifications', 700),
    ('platform.security.manage', 'Record findings and incidents, handle alerts, change detection rules', 710);
insert into platform_user_permission (user_id, permission_code)
    select user_id, p.code from platform_user_permission
    cross join (values ('platform.security.view'), ('platform.security.manage')) as p (code)
    where permission_code = 'platform.reference.manage';
