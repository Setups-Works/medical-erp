-- Branch comparison now has its own report screen (/reports/branches, RPT-10), so the report centre opens that one.
update report_type set route = '/reports/branches' where code = 'BRANCH_COMPARISON';
