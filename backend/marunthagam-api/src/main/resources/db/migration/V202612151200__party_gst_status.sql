-- party: what the GST portal said when the GSTIN was fetched (PTY-15, docs/product/GSTIN_FETCH.md). Read-only facts stored
-- with the party at creation; a GSTIN the portal shows as cancelled is refused, so only ACTIVE and SUSPENDED are stored.
alter table party
    add column gst_status       varchar(12),
    add column gst_legal_name   varchar(200),
    add column gst_cancelled_on date,
    add column gst_checked_at   timestamptz,
    add column gst_source       varchar(20),
    add constraint ck_party_gst_status check (gst_status is null or gst_status in ('ACTIVE', 'CANCELLED', 'SUSPENDED')),
    add constraint ck_party_gst_facts check ((gst_status is null) = (gst_checked_at is null)),
    add constraint ck_party_gst_cancelled check (gst_cancelled_on is null or gst_status = 'CANCELLED');
