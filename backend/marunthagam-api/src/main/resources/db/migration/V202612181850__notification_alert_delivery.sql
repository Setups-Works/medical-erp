-- notification: which alert findings were already delivered (NTF-05 evaluators).
-- An evaluator (low stock, near expiry, credit overdue, licence expiry, device not synced) scans live data each run;
-- a finding has a stable key (record id + expiry or due date, plus an ISO week where the alert repeats weekly). The
-- evaluator inserts the key first and notifies only when the insert is new, in one transaction, so a rerun never
-- raises the same finding twice and a failed run is retried. Not a business record: no audit, no update, no delete.

create table alert_delivery (
    tenant_id    uuid         not null references tenant (id),
    type_code    varchar(30)  not null references alert_rule_type (code),
    finding_key  varchar(200) not null,
    delivered_at timestamptz  not null,
    constraint pk_alert_delivery primary key (tenant_id, type_code, finding_key),
    constraint ck_alert_delivery_key check (finding_key = btrim(finding_key) and char_length(finding_key) >= 1)
);

-- The primary key already leads with tenant_id; this one serves "what was delivered lately" and later clean-up.
create index ix_alert_delivery_when on alert_delivery (tenant_id, delivered_at);

alter table alert_delivery enable row level security;
create policy tenant_isolation on alert_delivery using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
