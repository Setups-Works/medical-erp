-- imports: create missing masters on the fly (CAT-29). A job can be uploaded with that switched on; the dry run then
-- records what "will be created" so it is reviewed in one list before approval.
alter table import_job
    add column create_missing boolean not null default false,
    add column new_masters    jsonb   not null default '[]';
