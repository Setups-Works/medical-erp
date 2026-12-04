-- catalog: permissions of the Master bulk update page (ADR-0014; PAGES.md: /masters/bulk-update is for OW IM).
--   * catalog.bulk.update   preview a bulk change, start one, see the list and each job
--   * catalog.bulk.approve  approve or reject a job that is waiting for a second person
--
-- Builder's choice, Prakalya to confirm: OWNER and INVENTORY_MANAGER may start a bulk change; only OWNER decides
-- one that is waiting. Nobody decides their own job (checked in the service and by a constraint).
insert into permission (code, description) values
    ('catalog.bulk.update', 'Preview and start bulk changes to medicines'),
    ('catalog.bulk.approve', 'Approve or reject large bulk changes to medicines');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.bulk.update'),
    ('INVENTORY_MANAGER', 'catalog.bulk.update'),
    ('OWNER', 'catalog.bulk.approve');
