-- Correct a prescription linked to the wrong sale (CMP-03, POS-06): the link is taken off with a reason and stays in the
-- history. A register entry written by the sale itself is not a link anyone made, so linked_at stays null and it can't be removed.
alter table prescription add column linked_at timestamptz;
update prescription p set linked_at = p.updated_at
 where p.invoice_id is not null
   and exists (select 1 from audit_log a where a.tenant_id = p.tenant_id and a.entity_id = p.id::text
                  and a.summary = 'Linked a prescription to a sale');
alter table prescription add constraint ck_prescription_linked_at check (linked_at is null or invoice_id is not null);

create table prescription_link_removal (
    id                      uuid         primary key,
    tenant_id               uuid         not null references tenant (id),
    prescription_id         uuid         not null,
    invoice_id              uuid         not null,
    invoice_number_snapshot varchar(40)  not null,
    reason                  varchar(200) not null,
    linked_at               timestamptz  not null,
    removed_at              timestamptz  not null,
    removed_by              uuid         not null,
    constraint fk_prescription_link_removal foreign key (prescription_id, tenant_id) references prescription (id, tenant_id) on delete cascade,
    constraint ck_prescription_link_removal_reason check (length(btrim(reason)) between 3 and 200)
);
create index ix_prescription_link_removal on prescription_link_removal (tenant_id, prescription_id, removed_at desc);
alter table prescription_link_removal enable row level security;
create policy tenant_isolation on prescription_link_removal using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('compliance.prescription.unlink', 'Take a prescription off a sale it was linked to by mistake');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.prescription.unlink'),
    ('PHARMACIST', 'compliance.prescription.unlink'),
    ('BRANCH_MANAGER', 'compliance.prescription.unlink');
