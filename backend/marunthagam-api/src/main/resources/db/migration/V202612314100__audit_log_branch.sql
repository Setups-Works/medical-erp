-- The branch an audit entry is about (DSH-07), so the Activity page can be narrowed to one. Null: about the whole business,
-- or written before this column existed (entries are insert-only, so the old ones stay without). It is a label for filtering
-- and not part of the entry's hash, whose format does not change. No foreign key: an entry outlives what it is about.
alter table audit_log add column branch_id uuid;
create index ix_audit_log_tenant_branch on audit_log (tenant_id, branch_id, at desc) where branch_id is not null;
