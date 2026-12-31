-- CAT-01: the company that markets a medicine, when it is not the manufacturer.
alter table item add column marketed_by varchar(200);
alter table item add constraint ck_item_marketed_by
    check (marketed_by is null or (marketed_by = btrim(marketed_by) and marketed_by <> '' and marketed_by !~ '[[:cntrl:]]'));
