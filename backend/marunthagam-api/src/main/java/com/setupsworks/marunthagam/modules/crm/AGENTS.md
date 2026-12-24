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

## Customer feedback (ENG-02, `/crm/feedback`, `V202612301700`)
- Off until switched on (`PUT /api/v1/crm/feedback/settings`: approved template, days the link stays open, question). With it on, "Send on WhatsApp" on a bill uses that template with four placeholders (name, bill number, total, link) and makes the bill's link; a bill already sent keeps its link and is not sent twice. The base address is `meno.crm.feedback.link-base`.
- Public `GET|POST /api/v1/public/feedback/{token}` (rate-limited, no account): shop name, bill number and date, question; one answer (the same answer again is accepted, another is `409 CRM_FEEDBACK_ALREADY_SENT`), `410` once lapsed, `404` otherwise. Staff: `GET /api/v1/crm/feedback` (summary over sent and answered, filters by status and lowest rating), `PUT /{id}` (If-Match; seen / resolved with a note). The comment never goes into the audit text.
- Not built: sending the link by SMS or printing it on the bill, and sending the bill automatically at posting (it is sent when staff share it).

## Dose reminders (NTF-06, `/crm/reminders?type=dose`, `V202612301800`)
- `DoseReminderService` (`/api/v1/crm/dose-reminders`: list, settings, suggestions from the customer's bills, create with consent, change / pause by If-Match, `withdraw`, messages). Off until switched on with an approved template (name, medicine, time). The medicine name is sealed with `SensitiveFieldCipher` (no key set = plans are refused), takes part in key rotation (`DoseVaultTask`), and is named in messages only if the business switched that on. `DoseReminderJob` (`meno.crm.dose.cron`, every 10 minutes) sends each due time once (`crm_message_log`, ref `plan:date:time`), never later than `meno.crm.dose.grace-minutes`. A message needs both this consent and the customer's WhatsApp consent. Never put a medicine name or a patient name in a log or audit text.
- Not built: SMS delivery, the patient replying STOP on WhatsApp (staff record the withdrawal), and taking the times from a prescription's dose instructions (prescriptions do not record them).

## Customer support tickets (CRM-07, `/crm/tickets`, `V202612301900`)
- `TicketService` (`/api/v1/crm/tickets`): options, list (status `ACTIVE` = not resolved or closed; priority, assignee, search by number, subject or name; open and overdue counts; due soonest first), one with history, open (client id; numbered per business; due = priority's `resolve_hours`), change by If-Match (a new priority restarts the deadline from the opening time; resolving needs a resolution; only a resolved ticket closes; reopening clears it; changes are written to the history), notes (client id). Audit type `CUSTOMER_TICKET`. Not the same as tenancy's `SupportDeskService` (tickets to the Marunthagam team).
- Not built: customers opening tickets themselves, email or WhatsApp updates to the customer, and editing the category and priority lists in the app.
