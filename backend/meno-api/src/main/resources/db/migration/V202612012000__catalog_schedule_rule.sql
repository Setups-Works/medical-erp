-- catalog: Drug classification (/masters/schedules, CAT-03). One row per tenant and drug schedule (the platform list
-- lookup_option 'drug_schedule': OTC, G, H, H1, X, NDPS) holding what the pharmacy has confirmed about it: prescription
-- required, register required, retention years, and where the rule comes from. NOTHING is seeded: every value is a
-- statutory rule still marked "verify" in COMPLIANCE.md (R-18), so a schedule with no row, or a null column, means "not
-- confirmed yet". A row is created the first time someone records something. No sale is blocked by these values yet.
-- Access: new permission catalog.schedule.manage for the page's roles (OW PH).

insert into permission (code, description) values
    ('catalog.schedule.manage', 'See and record the rules of each drug schedule');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.schedule.manage'),
    ('PHARMACIST', 'catalog.schedule.manage');

create table schedule_rule (
    tenant_id          uuid         not null references tenant (id),
    schedule_code      varchar(50)  not null,
    schedule_list      varchar(50)  not null default 'drug_schedule',
    rx_required        boolean,
    register_required  boolean,
    -- A sanity bound, not a legal figure.
    retention_years    smallint,
    source             varchar(300),
    created_at         timestamptz  not null,
    created_by         uuid,
    updated_at         timestamptz  not null,
    updated_by         uuid,
    -- 1 on the first save, so "no row yet" (shown as version 0) can't be mistaken for a saved one.
    version            bigint       not null default 1,
    primary key (tenant_id, schedule_code),
    constraint ck_schedule_rule_list check (schedule_list = 'drug_schedule'),
    constraint ck_schedule_rule_retention check (retention_years is null or retention_years between 0 and 100),
    constraint ck_schedule_rule_source check (source is null or length(btrim(source)) between 1 and 300),
    foreign key (schedule_list, schedule_code) references lookup_option (list_code, code)
);

alter table schedule_rule enable row level security;
create policy tenant_isolation on schedule_rule using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
