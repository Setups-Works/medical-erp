-- SEC-06: a break-glass use that nobody has reviewed raises an alert again, so it can't be forgotten. The wait is a setting
-- (0 = no reminder); the reminder repeats at the same interval until the use is reviewed.
insert into privileged_setting (code, label, int_value, unit) values
    ('break_glass_review_hours', 'Remind staff when a break-glass use is still unreviewed after', 24, 'hours');

alter table break_glass_event add column reminded_at timestamptz;

-- The alert is a detection rule row so it shows on /platform/security like the others; it is raised by the reminder job, not by event counting.
insert into security_detection_rule (code, label, description, source, match, measure, group_by, threshold, window_minutes,
                                     outside_from, outside_to, severity, sort_order) values
    ('BREAK_GLASS_UNREVIEWED', 'Break-glass use not reviewed', 'The emergency staff account was used and nobody has reviewed it yet.', 'EVENT', 'BREAK_GLASS_UNREVIEWED', 'COUNT', 'USER', 1, 60, null, null, 'HIGH', 71);
