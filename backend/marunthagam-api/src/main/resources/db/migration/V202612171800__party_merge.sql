-- party: Party merge (/masters/parties/merge, PTY-31). A duplicate supplier or customer is merged into another party of
-- the same type and kept as history: it is never deleted, only made inactive and pointed at the party that survives.
-- Every module that stores a party id re-points its rows to the survivor when the merge happens (PartiesMerged event,
-- see modules/party/AGENTS.md). All rules are the builder's, Prakalya to confirm.

-- (party already has unique (id, tenant_id), uq_party_tenant_id, V202612012200.)
alter table party
    add column merged_into_id uuid,
    add column merged_at      timestamptz,
    add column merged_by      uuid;

-- Same tenant by construction; a party can't be merged into itself.
alter table party add constraint fk_party_merged_into
    foreign key (merged_into_id, tenant_id) references party (id, tenant_id);
alter table party add constraint ck_party_merged_not_self check (merged_into_id is null or merged_into_id <> id);
-- A merged party always says when it was merged and is always inactive (it can't be used, edited or reactivated).
alter table party add constraint ck_party_merged_state
    check ((merged_into_id is null) = (merged_at is null) and (merged_into_id is null or not is_active));

create index ix_party_tenant_merged_into on party (tenant_id, merged_into_id) where merged_into_id is not null;

-- Permission (ADR-0014). Builder's choice, Prakalya to confirm: merging cannot be undone and moves money documents,
-- so only OWNER gets it.
insert into permission (code, description) values
    ('party.record.merge', 'Merge a duplicate supplier or customer into another');

insert into role_permission (role, permission_code) values
    ('OWNER', 'party.record.merge');
