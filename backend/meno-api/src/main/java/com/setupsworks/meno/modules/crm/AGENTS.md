# crm module
Loyalty, segments, memberships and the CRM dashboard. Reads party and sales tables by SQL; depends only on `audit::api`, `sales::api`, `notification::api`.
- `GET/PUT /api/v1/crm/loyalty-program` (PTY-08). Off by default. The counter gives points and member discounts as bill discount.
- `GET/POST /api/v1/crm/loyalty-entries` (CRM-04): append-only ledger. `LoyaltyEarnListener` adds points after `SalePosted` commits. Returns and cancelled bills do not take points back yet (adjust by hand).
- `GET/POST /api/v1/crm/segments`, `GET .../{id}/members` (CRM-10): filled rules are ANDed; members are computed on read.
- `/api/v1/crm/memberships` (CRM-08): plans, members, cancel; `MEMBERSHIP_RENEWAL` alert to staff. The fee is recorded only (no voucher, no GST) ; free delivery is shown to the cashier.
- `GET /api/v1/crm/dashboard?days=` (CRM-03): active customers, refills due, points, members. Includes unresolved complaints.
- `GET/POST /api/v1/crm/complaints` (CRM-02): register with status, owner, due date, resolution and bill number.
- `GET /api/v1/crm/customers/{partyId}/benefits`: the counter offers the member discount as the bill discount and points as extra bill discount; the redemption is written to the ledger after the bill posts (not one transaction).
- `GET/POST /api/v1/crm/campaigns` (ENG-01): approved template, consenting customers, 500 at most, result per message. `CrmMessenger` is the only way crm sends. No real provider exists yet (`meno.whatsapp.provider` none or log).
- `/api/v1/crm/follow-ups` (CRM-06): staff follow-ups, open ones first.
- `/api/v1/crm/refills` (PTY-09): due list, settings, send now; `CustomerMessageJob` at 10:30 IST when automatic. The message carries the customer's name only.
- `/api/v1/crm/greetings` (CRM-12): birthdays, anniversaries, festivals; consent is the customer's WhatsApp opt-in (turning it off opts out). Dates never go into audit or logs.

- `SegmentService` implements `pricing.api.CustomerSegments`: which segments a customer is in, for offers (crm depends on `pricing::api`).
