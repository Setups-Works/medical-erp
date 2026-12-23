-- LIC-06: reminders before a license runs out.
insert into alert_rule_type (code, sort_order, label, description, threshold_unit, min_value, max_value, default_threshold)
    select 'LICENSE_EXPIRY', coalesce(max(sort_order), 0) + 1, 'License running out',
           'Your MENO license ends soon or has ended.', 'DAYS', 1, 90, 30 from alert_rule_type;
