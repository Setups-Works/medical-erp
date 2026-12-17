-- PLT-22: a scheduled refresh loads a list with no staff member behind it (loaded_by empty).
alter table reference_dataset_load alter column loaded_by drop not null;
