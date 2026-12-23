# crm module
Loyalty, segments, memberships and the CRM dashboard. Reads party and sales tables by SQL; depends only on `audit::api`, `sales::api`, `notification::api`.
- `GET/PUT /api/v1/crm/loyalty-program` (PTY-08). Off by default. Points are not yet taken off a bill at the counter and membership discounts are not applied in billing.
- `GET/POST /api/v1/crm/loyalty-entries` (CRM-04): append-only ledger. `LoyaltyEarnListener` adds points after `SalePosted` commits. Returns and cancelled bills do not take points back yet (adjust by hand).
- `GET/POST /api/v1/crm/segments`, `GET .../{id}/members` (CRM-10): filled rules are ANDed; members are computed on read.
- `/api/v1/crm/memberships` (CRM-08): plans, members, cancel; `MEMBERSHIP_RENEWAL` alert to staff. The fee is recorded only (no voucher, no GST) and billing does not apply the discount or free delivery yet.
- `GET /api/v1/crm/dashboard?days=` (CRM-03): active customers, refills due, points, members. No complaints figure until CRM-02 exists.
- `GET/POST /api/v1/crm/complaints` (CRM-02): register with status, owner, due date, resolution and bill number.
