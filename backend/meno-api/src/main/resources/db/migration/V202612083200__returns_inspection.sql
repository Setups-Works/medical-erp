-- returns: inspection of a returned line before stock re-entry (RET-08, /returns/inspection).
-- A pharmacist looks at each line of a returned sale and records its condition: SALEABLE, DAMAGED or EXPIRED
-- (docs/product/DOCUMENT_FIELDS.md section 4). This records the DECISION only: nothing moves stock. Posting the return,
-- putting saleable stock back through the ledger and the dump bucket (MKT-04) are not built.
-- Rules in this file are mine (Prakalya to confirm):
--  * the three inspection columns are set together or all null (null = not inspected yet);
--  * the line's restock_state follows the result (SALEABLE -> SALEABLE, DAMAGED / EXPIRED -> NOT_SALEABLE), written by
--    the service in the same statement; it stays a mark, nothing is restocked;
--  * the result can be changed until the return is posted (the service checks the return is DRAFT), no maker-checker.

alter table sales_return_line
    add column inspection_result varchar(10),
    add column inspected_at      timestamptz,
    add column inspected_by      uuid,
    add column inspection_note   varchar(200);

alter table sales_return_line add constraint ck_sales_return_line_inspection_result
    check (inspection_result is null or inspection_result in ('SALEABLE', 'DAMAGED', 'EXPIRED'));
alter table sales_return_line add constraint ck_sales_return_line_inspection_note
    check (inspection_note is null or length(btrim(inspection_note)) between 1 and 200);
-- result, time and person together; a note needs a result
alter table sales_return_line add constraint ck_sales_return_line_inspection_together
    check ((inspection_result is null) = (inspected_at is null)
       and (inspection_result is null) = (inspected_by is null)
       and (inspection_note is null or inspection_result is not null));

-- the worklist: pending lines of a tenant
create index ix_sales_return_line_inspection on sales_return_line (tenant_id, inspection_result);

insert into permission (code, description) values
    ('returns.inspection.view', 'See returned items waiting for inspection'),
    ('returns.inspection.manage', 'Record the condition of a returned item');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.inspection.view'),
    ('BRANCH_MANAGER', 'returns.inspection.view'),
    ('INVENTORY_MANAGER', 'returns.inspection.view'),
    ('PHARMACIST', 'returns.inspection.view'),
    ('OWNER', 'returns.inspection.manage'),
    ('BRANCH_MANAGER', 'returns.inspection.manage'),
    ('INVENTORY_MANAGER', 'returns.inspection.manage'),
    ('PHARMACIST', 'returns.inspection.manage');
