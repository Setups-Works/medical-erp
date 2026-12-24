-- taxation: GST configuration (/gst/settings, GST-09). The tenant's own effective-dated GST rate master (tax_rate)
-- and the HSN -> rate mapping (hsn_tax). NO statutory value is seeded: no rates, no HSN rows. What the rates are is
-- for the pharmacy's accountant to record (RULES_TO_CONFIRM.md; RESEARCHED_ANSWERS.md R-01 is "CA to confirm").
--
-- Rules marked "mine" are this task's own choices; Prakalya (BA) to confirm:
--   * a saved rate never changes: only valid_to can be set or changed (end-date it, add a new row for a change);
--   * a saved HSN mapping keeps its HSN, rate and start date: only valid_to can change;
--   * two rows with the same rate + cess must not overlap in time; one HSN has at most one mapping at any date.
--     PostgreSQL could enforce the overlaps with an exclusion constraint, but that needs the btree_gist extension,
--     which no migration or Azure config here enables. So the service checks overlaps and the unique indexes below
--     catch the same-start-date case; the trigger keeps rows immutable;
--   * percentages are 0 to 100 with at most 2 decimals (VALIDATION_AND_BUSINESS_RULES.md section 4).

create table tax_rate (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    rate        numeric(7,4)  not null,
    cess        numeric(7,4)  not null default 0,
    valid_from  date          not null,
    valid_to    date,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_tax_rate_rate check (rate between 0 and 100 and rate = round(rate, 2)),
    constraint ck_tax_rate_cess check (cess between 0 and 100 and cess = round(cess, 2)),
    constraint ck_tax_rate_period check (valid_to is null or valid_to >= valid_from),
    -- Target of hsn_tax's composite foreign key (an HSN row can only point at its own tenant's rate).
    constraint uq_tax_rate_tenant_id unique (id, tenant_id),
    constraint uq_tax_rate_start unique (tenant_id, rate, cess, valid_from)
);

create table hsn_tax (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenant (id),
    -- HSN codes are 4, 6 or 8 digits. There is no HSN master table yet, so this is free digits.
    hsn          varchar(8)   not null,
    tax_rate_id  uuid         not null,
    valid_from   date         not null,
    valid_to     date,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null default 0,
    constraint ck_hsn_tax_hsn check (hsn ~ '^[0-9]{4}([0-9]{2}){0,2}$'),
    constraint ck_hsn_tax_period check (valid_to is null or valid_to >= valid_from),
    constraint fk_hsn_tax_rate foreign key (tax_rate_id, tenant_id) references tax_rate (id, tenant_id),
    constraint uq_hsn_tax_start unique (tenant_id, hsn, valid_from)
);

create index ix_tax_rate_tenant_from on tax_rate (tenant_id, valid_from desc, id);
create index ix_hsn_tax_tenant_hsn on hsn_tax (tenant_id, hsn, valid_from desc);
create index ix_hsn_tax_tenant_rate on hsn_tax (tenant_id, tax_rate_id);

-- Immutability backstop (the service refuses first with a friendly error): only valid_to, audit columns and version
-- may change on a saved row.
create function tax_rate_immutable() returns trigger language plpgsql as $$
begin
    if new.tenant_id <> old.tenant_id or new.rate <> old.rate or new.cess <> old.cess
       or new.valid_from <> old.valid_from then
        raise exception 'tax_rate: only valid_to can change on a saved rate' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_tax_rate_immutable before update on tax_rate
    for each row execute function tax_rate_immutable();

create function hsn_tax_immutable() returns trigger language plpgsql as $$
begin
    if new.tenant_id <> old.tenant_id or new.hsn <> old.hsn or new.tax_rate_id <> old.tax_rate_id
       or new.valid_from <> old.valid_from then
        raise exception 'hsn_tax: only valid_to can change on a saved mapping' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_hsn_tax_immutable before update on hsn_tax
    for each row execute function hsn_tax_immutable();

alter table tax_rate enable row level security;
create policy tenant_isolation on tax_rate using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table hsn_tax enable row level security;
create policy tenant_isolation on hsn_tax using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Permission (ADR-0014). PAGES.md: the GST configuration page is for OW AC; reading needs it too.
insert into permission (code, description) values
    ('taxation.settings.manage', 'Set up GST rates and HSN rates');
insert into role_permission (role, permission_code) values
    ('OWNER', 'taxation.settings.manage'),
    ('ACCOUNTANT', 'taxation.settings.manage');
