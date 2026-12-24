-- inventory: blocking and recalling a batch (INV-20, /inventory/batches/[id]) with the reason why.
-- The reason is kept only while the batch is not ACTIVE; who changed it and when is in the audit trail. Rows blocked
-- before this file (none can exist outside tests: nothing could block a batch) may have no reason.
alter table batch add column block_reason varchar(200);
alter table batch add constraint ck_batch_block_reason check (
    block_reason is null or (status <> 'ACTIVE' and length(btrim(block_reason)) between 3 and 200));
-- finds the same batch in other branches
create index ix_batch_tenant_item_number on batch (tenant_id, item_id, batch_no, expiry_date);

-- PAGES.md: Batch details is for OW BM IM AU. There is no auditor role yet, so only the first three are granted.
insert into permission (code, description) values
    ('inventory.batch.block', 'Block, recall and release a batch in every branch');
insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.batch.block'),
    ('BRANCH_MANAGER', 'inventory.batch.block'),
    ('INVENTORY_MANAGER', 'inventory.batch.block');
