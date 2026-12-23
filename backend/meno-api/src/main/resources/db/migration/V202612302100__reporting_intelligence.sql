-- Customer and product intelligence (ANX-04, ANX-10, /reports/intelligence): permissions, two settings and an index. It reads posted documents and stores nothing.
insert into permission (code, description) values
    ('reporting.intelligence.view', 'See which customers and medicines need attention'),
    ('reporting.intelligence.export', 'Download the customer and medicine flags');
insert into role_permission (role, permission_code)
    select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('ACCOUNTANT')) r(role), permission p where p.code like 'reporting.intelligence.%';

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code) values
    ('reporting.churn_gap_percent', 'INTEGER', null, '200', 110, 1000, (select coalesce(max(sort_order), 0) + 1 from setting_definition),
     'A customer may be leaving after (percent of the usual gap)', '200 means twice the usual number of days between their bills. The same is used for a medicine a customer stopped buying.', 'REPORTS'),
    ('reporting.decline_percent', 'INTEGER', null, '20', 5, 95, (select coalesce(max(sort_order), 0) + 2 from setting_definition),
     'Declining from a fall of (percent)', 'Used on the intelligence page for customers and medicines: the last 90 days against the 90 days before.', 'REPORTS');

create index if not exists ix_sales_invoice_party_date on sales_invoice (tenant_id, party_id, doc_date) where party_id is not null and status = 'POSTED';
