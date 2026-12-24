-- Firms (PLT-02, /admin/firms) and branch settings (PLT-03, /admin/branches).
--
-- A firm is a `company` row: onboarding made the first one (is_primary); more can be added later, each with its own
-- GSTIN. The table already allowed that (only the primary and the GSTIN are unique per tenant). What was missing:
--   * edition per company (MULTI_TENANCY.md: Retail / Wholesale / Both). Stored and shown; nothing enforces it yet
--     (EditionGuard / LIC-05 are not built).
--   * active: a firm is switched off, never deleted (posted documents keep pointing at it). The primary firm can't be.
-- A branch gains its own contact details, and licences can already hang on a branch (licence.branch_id) but had no
-- unique rule, so one is added: one licence per kind per branch.
-- Rules chosen by the builder, Prakalya to confirm: edition list, the primary firm can't be switched off.

alter table company
    add column edition varchar(20) not null default 'BOTH',
    add column active  boolean     not null default true,
    add constraint ck_company_edition check (edition in ('RETAIL', 'WHOLESALE', 'BOTH')),
    add constraint ck_company_primary_active check (not is_primary or active);

-- The GSTIN's last character is a check character (VALIDATION_AND_BUSINESS_RULES.md §4: base-36 values of characters
-- 1-14, weights 1, 2, 1, 2..., sum the two base-36 digits of each product, check = (36 - sum mod 36) mod 36). The
-- format was already a CHECK; this adds the check character, so a typing mistake can't reach the table from any
-- writer. NOT VALID: new and changed rows are checked, rows saved before this migration are not re-scanned.
create function gstin_check_character_ok(g text) returns boolean
    language plpgsql immutable as $$
declare
    digits constant text := '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ';
    total  int := 0;
    p      int;
begin
    if g is null then
        return true;
    end if;
    if length(g) <> 15 then
        return false;
    end if;
    for i in 1..14 loop
        p := (position(substr(g, i, 1) in digits) - 1) * case when i % 2 = 1 then 1 else 2 end;
        total := total + p / 36 + p % 36;
    end loop;
    return substr(digits, ((36 - total % 36) % 36) + 1, 1) = substr(g, 15, 1);
end;
$$;
alter table company add constraint ck_company_gstin_check check (gstin_check_character_ok(gstin::text)) not valid;

-- A branch, licence or financial year points at a firm of the same business (the plain foreign keys only prove the
-- firm exists; row-level security doesn't apply inside a foreign-key check).
alter table company add constraint uq_company_tenant_id unique (id, tenant_id);
alter table branch add constraint fk_branch_company_tenant
    foreign key (company_id, tenant_id) references company (id, tenant_id);
alter table financial_year add constraint fk_fy_company_tenant
    foreign key (company_id, tenant_id) references company (id, tenant_id);
alter table licence add constraint fk_licence_company_tenant
    foreign key (company_id, tenant_id) references company (id, tenant_id);

insert into lookup_option (list_code, code, label, sort_order) values
    ('edition', 'RETAIL', 'Retail', 1),
    ('edition', 'WHOLESALE', 'Wholesale', 2),
    ('edition', 'BOTH', 'Retail and wholesale', 3);

alter table branch
    add column phone varchar(13),
    add column email varchar(254),
    add constraint ck_branch_phone check (phone is null or phone ~ '^\+91[6-9][0-9]{9}$'),
    add constraint ck_branch_email check (email is null or email = lower(email));

-- A branch's licence must belong to the same business as the branch (the plain fk_licence_branch only proves the
-- branch exists), and a branch holds one licence of each kind.
alter table licence add constraint fk_licence_branch_tenant
    foreign key (branch_id, tenant_id) references branch (id, tenant_id);
create unique index ux_licence_branch_kind on licence (tenant_id, branch_id, kind) where branch_id is not null;

insert into permission (code, description) values
    ('tenancy.firm.view', 'See the firms (companies) of the business'),
    ('tenancy.firm.manage', 'Add, change and switch off firms'),
    ('tenancy.branch.view', 'See the branches and their settings'),
    ('tenancy.branch.manage', 'Add and change branches, their address, contact and licences');

-- Firms: owner only (PAGES.md "OW"). Branches: PAGES.md lists OW BM; a branch manager may look, only the owner changes.
insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.firm.view'),
    ('OWNER', 'tenancy.firm.manage'),
    ('OWNER', 'tenancy.branch.view'),
    ('OWNER', 'tenancy.branch.manage'),
    ('BRANCH_MANAGER', 'tenancy.branch.view');
