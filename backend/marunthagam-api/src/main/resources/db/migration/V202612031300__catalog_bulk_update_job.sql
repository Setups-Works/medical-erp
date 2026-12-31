-- catalog: master bulk update (/masters/bulk-update, PLT-25). One row per bulk change request ("job"): which
-- medicines (the Medicine list's filter), which fields get which new value, how many rows it changes, and where it
-- stands. A small change is applied at once (APPLIED); a change to more rows than the approval threshold waits as
-- PENDING_APPROVAL for a second person (maker-checker) and ends APPLIED or REJECTED. Jobs are never deleted.
--
-- entity is the kind of master being changed (ITEM today). It is a shape check, not a list, so the parties join with a
-- handler and no migration. filter / changes are what the person chose, as JSON; the code reads them back to re-run the
-- same selection at approval time. A cleared field is a JSON null in changes.
create table bulk_update_job (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    -- 1, 2, 3 ... per tenant; shown as BU-000012 (the prefix is configuration).
    job_number      bigint       not null,
    entity          varchar(30)  not null,
    filter          jsonb        not null default '{}'::jsonb,
    changes         jsonb        not null,
    affected_count  integer      not null,
    status          varchar(20)  not null,
    approved_by     uuid,
    approved_at     timestamptz,
    rejected_by     uuid,
    rejected_at     timestamptz,
    reject_reason   varchar(200),
    -- When the medicines were changed (the job's own creation for a small change, the approval for a large one).
    applied_at      timestamptz,
    created_at      timestamptz  not null,
    created_by      uuid         not null,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    constraint ck_bulk_update_job_number check (job_number > 0),
    constraint ck_bulk_update_job_entity check (entity ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_bulk_update_job_filter check (jsonb_typeof(filter) = 'object'),
    constraint ck_bulk_update_job_changes check (jsonb_typeof(changes) = 'object' and changes <> '{}'::jsonb),
    constraint ck_bulk_update_job_count check (affected_count > 0),
    constraint ck_bulk_update_job_status check (status in ('PENDING_APPROVAL', 'APPLIED', 'REJECTED')),
    -- Who decided and when go together with the status: a waiting job has nothing; an applied one has an approver
    -- only when it needed one; a rejected one always has its rejecter.
    constraint ck_bulk_update_job_state check (
        (status = 'PENDING_APPROVAL' and applied_at is null and approved_by is null and approved_at is null
            and rejected_by is null and rejected_at is null)
        or (status = 'APPLIED' and applied_at is not null and rejected_by is null and rejected_at is null
            and (approved_by is null) = (approved_at is null))
        or (status = 'REJECTED' and applied_at is null and approved_by is null and approved_at is null
            and rejected_by is not null and rejected_at is not null)),
    constraint ck_bulk_update_job_reason check (reject_reason is null
        or (status = 'REJECTED' and length(btrim(reject_reason)) between 1 and 200)),
    -- Maker-checker: nobody approves or rejects their own job.
    constraint ck_bulk_update_job_checker check ((approved_by is null or approved_by <> created_by)
        and (rejected_by is null or rejected_by <> created_by))
);
create unique index ux_bulk_update_job_tenant_number on bulk_update_job (tenant_id, job_number);
create index ix_bulk_update_job_tenant_created on bulk_update_job (tenant_id, created_at desc, id);
create index ix_bulk_update_job_tenant_status on bulk_update_job (tenant_id, status, created_at desc, id);

alter table bulk_update_job enable row level security;
create policy tenant_isolation on bulk_update_job using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- A job is a record of a decision: never deleted, and once it is APPLIED or REJECTED it never changes again.
create function bulk_update_job_guard() returns trigger language plpgsql as $$
begin
    if tg_op = 'DELETE' then
        raise exception 'bulk_update_job rows are never deleted' using errcode = 'restrict_violation';
    end if;
    if old.status <> 'PENDING_APPROVAL' then
        raise exception 'a decided bulk update job cannot change' using errcode = 'restrict_violation';
    end if;
    return new;
end
$$;
create trigger bulk_update_job_guard before update or delete on bulk_update_job
    for each row execute function bulk_update_job_guard();
