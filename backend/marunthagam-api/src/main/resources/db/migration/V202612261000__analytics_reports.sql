-- RPT-08, ACX-12, RPT-21, ANX-09: permissions and the settings the reports read.
insert into permission (code, description) values
    ('reporting.gst.view', 'See the GST tax report'), ('reporting.gst.export', 'Download the GST tax report'),
    ('reporting.cashflow.view', 'See the cash-flow report'), ('reporting.cashflow.export', 'Download the cash-flow report'),
    ('reporting.commission.view', 'See the commission and TDS register'),
    ('reporting.commission.export', 'Download the commission and TDS register'),
    ('reporting.retention.view', 'See customer retention'), ('reporting.retention.export', 'Download customer retention');
insert into role_permission (role, permission_code)
    select r.role, p.code from (values ('OWNER'), ('ACCOUNTANT')) r(role), permission p
    where p.code like 'reporting.gst.%' or p.code like 'reporting.cashflow.%' or p.code like 'reporting.commission.%';
insert into role_permission (role, permission_code)
    select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER')) r(role), permission p
    where p.code like 'reporting.retention.%';

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code) values
    ('reporting.commission_tds_basis_points', 'INTEGER', null, '0', 0, 3000, (select coalesce(max(sort_order), 0) + 1 from setting_definition),
     'TDS on commission, in hundredths of a percent', '200 means 2%. 0 leaves TDS out. Confirm the rate and who it applies to with your accountant.', 'REPORTS'),
    ('reporting.commission_tds_threshold', 'INTEGER', null, '20000', 0, 10000000, (select coalesce(max(sort_order), 0) + 2 from setting_definition),
     'TDS threshold on commission (rupees)', 'No TDS is shown while a salesman''s commission for the period is at or below this.', 'REPORTS'),
    ('reporting.lapsed_customer_days', 'INTEGER', null, '90', 15, 730, (select coalesce(max(sort_order), 0) + 3 from setting_definition),
     'A customer has lapsed after (days)', 'Days without a bill before a customer counts as lapsed.', 'REPORTS'),
    ('reporting.refill_grace_percent', 'INTEGER', null, '20', 0, 100, (select coalesce(max(sort_order), 0) + 4 from setting_definition),
     'Grace on a refill (percent of the usual gap)', 'A repeat purchase within the usual gap plus this much counts as on time.', 'REPORTS');
