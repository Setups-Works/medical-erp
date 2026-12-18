-- files: retention of attachments (ADM-09 for attachments, R-09). An attachment cannot be removed before its
-- retain_until date, or at all while the business has a legal hold. Retention here protects; nothing is deleted by age.
-- R-09: GST records are kept until 72 months after the due date of the annual return (GSTR-9, 31 December after the
-- year), at most about 7 years 9 months after a document; the default of 8 years covers that. ⚠ CA + pharmacist to confirm.
alter table document_attachment add column retain_until date;

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code, pattern) values
    ('attachments.retention_years', 'INTEGER', null, '8', 0, 30, 40, 'Keep attachments for (years)',
     'An attachment cannot be removed until this many years after it was added. 0 means it can be removed at once. Records under GST are kept about 7 years 9 months at most, so 8 is the safe starting value.',
     'ATTACHMENTS', null),
    ('attachments.legal_hold', 'BOOLEAN', null, 'false', null, null, 50, 'Legal hold: keep every attachment',
     'Turn on while an appeal, proceeding or investigation is pending. No attachment can be removed while it is on.',
     'ATTACHMENTS', null);
