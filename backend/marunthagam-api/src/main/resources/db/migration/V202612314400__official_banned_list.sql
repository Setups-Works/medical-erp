-- The official banned list (CAT-12, CMP-06, R-28): Marunthagam staff load the section 26A notices as reference data, and
-- each pharmacy is shown its medicines with the same salts. Nothing is seeded, and a match blocks nothing by itself: the
-- pharmacist records the entry (compliance_banned_drug) or says it is not the same medicine.

-- The salts of a composition text, without strengths, brackets or order: "Caffeine (30mg) + Paracetamol 500 mg" and
-- "paracetamol+caffeine" are both 'caffeine+paracetamol'. Null when no salt is left. Only built-in functions, so it can
-- be indexed.
create function drug_salt_key(composition text) returns text
    language sql immutable parallel safe
    as $$
    select string_agg(salt, '+' order by salt collate "C")
      from (select distinct btrim(regexp_replace(part, '[^a-z0-9]+', ' ', 'g')) as salt
              from regexp_split_to_table(
                       regexp_replace(
                           regexp_replace(lower(composition), '\([^)]*\)', ' ', 'g'),
                           '\m[0-9]+([.,][0-9]+)*\s*(mg|mcg|µg|gm|g|ml|iu|%|units?)?(\s*/\s*[0-9.]*\s*(mg|gm|g|ml))?(\s*[wv]/[wv])?(?![a-z0-9])|\m(ip|bp|usp)\M',
                           ' ', 'g'),
                       '\+|&|,|;|\mand\M|\mwith\M') as part) salts
     where salt <> ''
    $$;

create table ref_banned_drug (
    -- Made from the notice number and the salts, so the same notice keeps its id when the list is loaded again.
    id           uuid         primary key,
    title        varchar(200) not null,
    composition  varchar(500) not null,
    salt_key     text         not null,
    reference_no varchar(100) not null,
    notified_on  date         not null,
    constraint ck_ref_banned_title check (title = btrim(title) and length(title) > 0),
    constraint ck_ref_banned_reference check (reference_no = btrim(reference_no) and length(reference_no) > 0),
    constraint ck_ref_banned_salt check (salt_key = drug_salt_key(composition))
);
create index ix_ref_banned_salt on ref_banned_drug (salt_key);
create index ix_item_salt_key on item (tenant_id, drug_salt_key(composition)) where composition is not null;

update reference_dataset
   set loadable = true, owner_module = 'platform',
       description = 'Drugs and combinations prohibited under section 26A. Each pharmacy is shown its medicines with the same salts.'
 where code = 'BANNED_DRUG';

-- "Not the same medicine": the pharmacist looked at a match and turned it down.
create table compliance_banned_match_dismissal (
    tenant_id   uuid         not null references tenant (id),
    notice_id   uuid         not null,
    item_id     uuid         not null,
    note        varchar(200) not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    primary key (tenant_id, notice_id, item_id),
    constraint fk_banned_dismissal_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_banned_dismissal_note check (note = btrim(note) and length(note) between 3 and 200
        and note !~ '[[:cntrl:]]')
);
alter table compliance_banned_match_dismissal enable row level security;
create policy tenant_isolation on compliance_banned_match_dismissal
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- One notice can cover several of a pharmacy's medicines, so the medicine is part of "the same notice twice".
drop index ux_banned_drug_active_notice;
create unique index ux_banned_drug_active_notice
    on compliance_banned_drug (tenant_id, kind, lower(title), coalesce(batch_no, ''), lower(reference_no),
        coalesce(item_id, '00000000-0000-0000-0000-000000000000'::uuid))
    where status = 'ACTIVE';
