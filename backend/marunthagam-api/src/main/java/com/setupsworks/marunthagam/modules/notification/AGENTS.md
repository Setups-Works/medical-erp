# Module `notification` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P4–P5 · **Features:** NTF-01…05

## Built: ready-made WhatsApp messages (24-12-2026)
- A linked phone falls back to the library wording when the business has no text of its own, so the automatic messages work without setup. `api.ReadyTemplates.ready(name)` (used by `crm` wherever an approved template is required) copies a library message into the list, approved, on a linked phone only. Cloud API rules are unchanged (Meta approval).
- Library wording is signed `{{shop}}`, replaced by `api.BusinessName` (implemented by `tenancy`). See docs/product/WHATSAPP_MESSAGES.md.

## Built: email templates (NTF-09, 31-12-2026)
- Every email goes out as HTML + plain text in one light design (`service/EmailRenderer`: colours are the light tokens of `packages/ui`, written out because mail apps ignore CSS variables). The wording is a row in `email_template`, changed by Marunthagam staff on `/platform/email-templates` through `api.EmailTemplates` (the platform module checks `platform.email.manage` and writes `platform_change`).
- **Adding an email:** a migration row in `email_template` (code, wording, `variables` with samples, `has_button`), then `new OutgoingEmail(to, subject, text).using("CODE", EmailSender.values("name", …), link)`. `subject` / `text` are the fallback when the template can't be read: an email is never lost because of its template.
- Values are escaped and never read as template text. `required` variables can't be removed from the body. The button's address always comes from code and must be http(s).
- The top of the email shows `senderName` (the business), else Marunthagam. A business's own footer (`OutboundPolicy.emailFooter`) stands above the shared one (`email_layout`).
- Payment reminder emails now carry the business's sender name and reply-to (`EmailIdentity`).
- Not here: the messages staff pick in the onboarding pipeline are still `onboarding_nudge_template` rows; SETUP_REMINDER is only the frame around them. Emails are in English only.
- Errors: EMAIL_TEMPLATE_NOT_FOUND (404), EMAIL_TEMPLATE_INVALID / EMAIL_TEMPLATE_VARIABLE_UNKNOWN / EMAIL_TEMPLATE_VARIABLE_REQUIRED (400, with `field`), COMMON_VERSION_CONFLICT (409).

## Built so far (26-11-2026)
- `api/EmailSender` + `SmtpEmailSender` (spring-boot-starter-mail, `spring.mail.*` from `MENO_MAIL_*`, sender `MENO_MAIL_FROM`). No host → logged (recipient domain + subject only), not sent. Used by identity for verification links, sent after commit.
- `api/SmsSender` + `ConfiguredSmsSender` (`meno.sms.provider` from `MENO_SMS_PROVIDER`): `none` (default; `enabled()` false, callers answer NOTIFICATION_CHANNEL_DISABLED) or `log` (application-local.yml only: prints the message, which holds the OTP). A real provider (DLT templates) comes with INT-02. Used by identity for the mobile OTP, sent after commit.
- Deviation from the plan below: identity depends on `notification::api` (not the other way) for one-time links, so raw tokens never sit in `event_publication`. Template-based notifications (rule 1) keep the event route.

## Built so far (P4, Notifications page, Hub BE #1166, 06-12-2026)
- `V202612061400__notification_centre.sql`: tables `notification`, platform list `alert_rule_type`, `alert_rule` (see DATA_MODEL.md), permission group `notification`, permissions `notification.rule.view` / `.manage` (OWNER, BRANCH_MANAGER: the settings page's OW BM). Reading and marking your own notifications needs no permission (it is your own inbox).
- `GET /api/v1/notifications?unread&page&size` (page envelope + `unreadCount`; newest first; every statement names the tenant AND the person, so a colleague's or another business's notification is simply not found), `GET /notifications/unread-count`, `POST /notifications/{id}/read` (204, repeat is fine, someone else's is 404 `NOTIFICATION_NOT_FOUND`), `POST /notifications/read-all` (`{ updated }`). `NotificationCentreService` + `NotificationStore` (JDBC) + `NotificationController`. Marking read is personal state and is not audited (listed in `AgentGuardsTest` NOT_AUDITED with that reason).
- `GET /api/v1/alert-rules` (all five rules: choice or default, `thresholdUnit`, `minValue` / `maxValue`, `version` 0 until first saved) and `PUT /alert-rules/{code}` `{ enabled, threshold }` with `If-Match` (428 without; stale 409 `COMMON_VERSION_CONFLICT`; saving the values already in force changes nothing and is not audited). A rule with a unit needs a threshold inside its range (400 `NOTIFICATION_RULE_THRESHOLD_REQUIRED` / `_RANGE`), one without must send none (`_NOT_ALLOWED`); unknown code 404 `NOTIFICATION_RULE_UNKNOWN`. `AlertRuleService` (audited: audit entity ALERT_RULE, before / after = enabled + threshold) + `AlertRuleStore` (JDBC) + `AlertRuleController`.
- **Public API `notification.api.InAppNotifier.notify(userId, Notice)`**: how any module puts a notice in a person's centre, inside the caller's transaction, tenant from `TenantContext`; bad input (kind not upper-case, title / body too long or padded, link that is not an in-app path, a person from another business) throws `IllegalArgumentException`.
- Rules (mine, Prakalya to confirm): the rule defaults and ranges above; a threshold is a whole number of days or hours; alert rules are per business (not per user, role or channel yet: NTF-05 names the five rules only; per-user and per-channel choices are ADM-04).
- **Not built:** email, WhatsApp and SMS delivery (NTF-02..04), unread badge in the header. (Push is built, see "Built: push to phones".) (The evaluators that raise the five alerts are built, see "Built: alert evaluators" below.)

## Built so far (P4, Email notifications page, Hub BE #1256, 09-12-2026)
- `V202612092100__notification_email_setting.sql`: table `email_setting` (see DATA_MODEL.md), permissions `notification.email.view` / `.manage` (OWNER only: the page's OW).
- `GET /api/v1/email-settings` (ETag = version, 0 until first saved; `serverConfigured` false when `spring.mail.host` is empty), `PUT` with `If-Match` (428 without, stale 409 `COMMON_VERSION_CONFLICT`; the same values change nothing and are not audited; audited otherwise, entity `EMAIL_SETTING`), `POST /email-settings/test` `{ to }` (one per business per 30 s, kept in memory). `EmailSettingService` + `EmailSettingStore` (JDBC) + `EmailSettingController`.
- `EmailSender.OutgoingEmail` has optional `senderName` and `replyTo` (3-argument constructor kept). `SmtpEmailSender` puts the name in front of Marunthagam's own From address (never a business's domain) and sets Reply-To; a name that could break the header is dropped.
- `EmailSettingService.allows(Kind)` (INVOICES, REPORTS, ALERTS): false until the business switched email on and allowed that kind. The senders that email invoices, reports and alerts must check it and send after commit (rule 2).
- Rules (mine, Prakalya to confirm): off until saved; all kinds on once enabled; sender name 2 to 60 characters without `< > " @ , ; :`; owner only.
- **Not built:** the emailing itself (it comes with invoices / reports / alerts), per-business templates, delivery log and bounces, own SMTP or sending domain, per-user choices (ADM-04).

## Purpose
In-app, email, WhatsApp, SMS notifications and alert rules.

## Owns tables
notification, notification_template, channel_config, alert_rule, email_setting

## Public API (`notification.api`)
Notifier.send(NotificationRequest)

## Events published
—

## Allowed dependencies
audit::api (alert rule changes); planned: tenancy::api, identity::api

## Error codes
NOTIFICATION_CHANNEL_DISABLED, NOTIFICATION_NOT_FOUND (404), NOTIFICATION_RULE_UNKNOWN (404), NOTIFICATION_RULE_THRESHOLD_REQUIRED / _NOT_ALLOWED / _RANGE (400)

## Module rules
1. Listens to events (InvoicePosted, StockLow, BatchExpiring, PaymentOverdue).
2. Sending is async and retried; failures never roll back business transactions.
3. Templates per tenant; WhatsApp/SMS use pre-approved templates only.

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Built: who gets which alert (ADM-04, Hub BE #1266, 10-12-2026)
- `V202612101100__notification_mute.sql`: `notification_mute` (a row = off, for one role or one person). No row = on.
- `GET /api/v1/notification-choices/mine`, `PUT /mine/{code}` `{ enabled }` (no permission: own inbox); `GET /roles` (`notification.rule.view`), `PUT /roles/{role}/{code}` (`.manage`; 404 `NOTIFICATION_ROLE_UNKNOWN`). Idempotent switches (no version); changes audited as ALERT_RULE.
- `InAppNotifier.notify` now returns **null** when the person switched that kind off, or every one of their roles has it off. Kinds that are not alert rules are always delivered.
- Role names come through `api/RecipientRoles`, implemented by identity (identity already depends on this module, so not the other way).
- Rules (builder's, Prakalya to confirm): default everything on. No channel choice: only in-app delivers alerts.

## Built: alert evaluators (NTF-05, 18-12-2026)
- `V202612181850__notification_alert_delivery.sql`: `alert_delivery(tenant_id, type_code, finding_key, delivered_at)`, primary key = those three, RLS, index `(tenant_id, delivered_at)`. A claim table like `party_licence_reminder`: not a business record, no audit, no update or delete.
- Ports in `notification.api`: `AlertSource` (`code()`, `scan(tenantId, threshold, today, now)` returns `Finding(key, recipients, notice)`; helpers `week(day)` and `cut(text, max)`), `AlertRules.effective(tenantId, code)` (the saved choice or the platform default; implemented by `AlertRuleReader`), `AlertRecipients.holdersOf(tenantId, permission)` (implemented in identity as `AlertRecipientsService`: identity already depends on notification, so tenancy, which identity depends on, can find recipients without a module cycle).
- `AlertEvaluationJob` (`@Scheduled`, default every hour at minute 15, Asia/Kolkata; `meno.notification.alerts.enabled` / `.cron` / `.max-per-source`, default 200) lists active businesses as the system, then runs `AlertEvaluationService.evaluate(tenantId)` as each business; one business failing never stops the others. The service injects `List<AlertSource>`; per source, in one transaction: read the rule, skip when off, scan, claim each finding key (`insert ... on conflict do nothing`), notify each recipient through `InAppNotifier` (which applies mutes). A failure rolls the claims back with the notices, so the next run retries. A finding with nobody to tell is not claimed (so it is raised once someone can receive it). A source failing is logged and the others still run. The per-run cap counts only new findings; the rest follow next hour.
- Sources, each in the module that owns the data (reading only, through its own `repository/*AlertStore`):
  - `LOW_STOCK` (inventory `LowStockAlertSource`): item and branch with `item_branch_setting.min_qty > 0` and stock in ACTIVE batches (`stock_balance`) at or under it. Key `itemId:branchId:ISO-week`: repeats weekly. Recipients: `inventory.lowstock.view`. Link `/inventory/low-stock`. Unlike the Low stock page, blocked and recalled batches do not count as on hand (they cannot be sold).
  - `NEAR_EXPIRY` (inventory `NearExpiryAlertSource`): ACTIVE batch with qty > 0 and `expiry_date` from today to today + days. Key `batchId:expiryDate`: once. Expired stock is the Expired stock page's job. Recipients: `inventory.stock.view`. Link `/inventory/expiry`.
  - `CREDIT_OVERDUE` (party `CreditOverdueAlertSource`): `party_opening_bill` rows with side DR of active customers and retailers with `due_date <= today - days`. Key `billId:ISO-week`: repeats weekly. Recipients: `party.outstanding.view`. Only opening bills exist: there are no receipts or allocations and no credit-sale invoices yet (sales posting is P6), so nothing settles a bill and nothing else is watched. Credit-sale invoices join once their outstanding exists.
  - `LICENCE_EXPIRY` (tenancy `LicenceExpiryAlertSource`): the business's own `licence` rows with `valid_to <= today + days`, expired ones included. Key `licenceId:validTo:expiring|expired`: one notice while running out (warning) and one when expired (critical). Recipients: `tenancy.firm.manage`. Link `/onboarding/licences`. Suppliers' and customers' licences stay with the party module reminders (PTY-19).
  - `DEVICE_NOT_SYNCED` (sync `DeviceNotSyncedAlertSource`): ACTIVE devices whose `last_sync_at` (or `created_at` when never synced) is older than the hours. Key `deviceId:lastSyncMillis|never:ISO-week`. Recipients: `sync.device.manage`. Link `/onboarding/devices`.
- To add an alert: add its row to `alert_rule_type`, implement `AlertSource` in the module that owns the data (with its `allowedDependencies` listing `notification::api`), done: the evaluator finds it as a bean.
- Rules (builder's, R-62, confidence C, Prakalya to confirm): the recipients above, weekly repetition for stock, credit and device alerts, once for expiry and licences, blocked batches not counted as stock.

## Built: channels per role and person (ADM-04, Hub BE #1266, 18-12-2026)
- `V202612181900__notification_channel_choice.sql`: platform list `notification_channel` (EMAIL, SMS, WHATSAPP) and `notification_channel_choice` (a row = "also send this alert by this channel", for one role or one person; RLS; unique per target).
- `GET /api/v1/notification-channels` (each channel with `available` and `unavailableReason`), `GET /mine`, `PUT /mine/{code}/{channel}` `{ enabled }` (no permission: own inbox), `GET /roles` (`notification.rule.view`), `PUT /roles/{role}/{code}/{channel}` (`.manage`). Errors: 404 `NOTIFICATION_CHANNEL_UNKNOWN`, 409 `NOTIFICATION_CHANNEL_DISABLED` (switching ON a channel that cannot send; switching off always works). Changes audited as ALERT_RULE.
- Availability: EMAIL = `EmailSettingService.canSend(ALERTS)` (business switched alert email on AND Marunthagam has a mail server); SMS = `SmsSender.enabled()`; WHATSAPP = never (no provider; the page says so, nothing is faked).
- `InAppNotifier.notify` now also fans out after commit (`NotificationChannelService.fanOut`): to a person who opted in (own row or any role's row) on an available channel, using the email / mobile on their profile (`RecipientRoles.contactOf`, answered by identity). Failures are logged, never thrown. Only title (and body) are sent; no patient data.
- Rules (builder's, Prakalya to confirm): all three channels opt-in (default off); a person gets a channel if their own row or any of their roles' rows exists; in-app stays the base channel and its switch (`notification_mute`) still silences the alert completely.

- `EmailSender.OutgoingEmail` may carry `attachments` (`EmailSender.Attachment`: name, content type, bytes); `SmtpEmailSender` then sends a multipart message. Used by account statements (PTY-13). Keep attachments small.

## SMS integration (NTF-04, `/admin/integrations/sms`, 23-12-2026)
- `V202612232500` (DATA_MODEL.md). `SmsIntegrationService` / `SmsStore` / `SmsIntegrationController` (`/api/v1/sms`): `GET` (transport available, settings, templates, the last 20 results, option lists, limits), `PUT /settings` (If-Match; sender header 3 to 11 capitals, entity id 10 to 25 digits; on needs both and a live template), `POST /templates`, `PUT /templates/{id}` (If-Match; DLT id and category, text with `{#var#}`; one live per purpose; the only live template cannot be switched off while SMS is on), `POST /test` (a live template, sample values, one per `meno.sms.dlt.test-gap-seconds`). `notification.sms.view|manage` (owner); audited (`SMS_SETTING`, `SMS_TEMPLATE`).
- `api/TenantSms` + `TenantSmsService`: `ready(purpose)` and `send(purpose, to, values)` for other modules (current tenant): renders the live template (value count must match, each value one line up to `meno.sms.dlt.variable-max`), sends through `SmsSender` with the header, entity id and template id, logs the masked number and keeps the last result. Used by the stock-request message (`STOCK_AVAILABLE`). The platform's own OTP messages still use `SmsSender` directly.
- `SmsSender.OutgoingSms` gained senderId / entityId / templateId. `ConfiguredSmsSender`: `none`, `log`, or `http` (`meno.sms.http.url`, `.api-key`: POST `{to, message, senderId, entityId, templateId}` with `Authorization: Bearer`, any non-2xx fails). The provider account and key are outside the repo. Notification cannot use `tenancy::api` (tenancy depends on it), so the option lists are read from `lookup_option` here.
- **Fast2SMS (30-12-2026):** `MENO_SMS_PROVIDER=fast2sms` + `MENO_SMS_FAST2SMS_API_KEY`: POST `/dev/bulkV2`, route `dlt_manual`, with the business's own header, entity id and template id. Accepted only on 200 with `return: true`; the refusal reason (digits hidden) is kept as the last error. Tested against a stub, never the real service.
- **Marunthagam's own messages** carry a `kind`; `SmsSender.ready(kind)` says if one can go out. With Fast2SMS that needs `MENO_SMS_DLT_SENDER_ID`, `MENO_SMS_DLT_ENTITY_ID` and a template id. Register exactly this text on the DLT portal: `MENO_SMS_DLT_TEMPLATE_VERIFICATION` = "{#var#} is your Marunthagam verification code. It works for {#var#} minutes. Do not share it."; `MENO_SMS_DLT_TEMPLATE_INVITATION` = "{#var#} invited you to Marunthagam as {#var#}. Join: {#var#} (valid {#var#} days)" (the link's domain must be whitelisted there too). Alerts (`ALERT`) are free text, which DLT does not allow, so the SMS channel shows as unavailable for them.
- **Payment reminders** use the pharmacy's own `PAYMENT_REMINDER` template when it is live (three variables: bill number, amount, due date).
- MSG91 was looked at and not built: its flow API wants MSG91's own template id and named variables, not the DLT ids a business enters here.
- Not built: delivery receipts, the other providers, the Integrations hub page (ADM-01, builds on the WhatsApp page, P6).

## WhatsApp usage and cost (NTF-08, `/admin/integrations/whatsapp/usage`, 24-12-2026, `V202612241800`)
- `ConfiguredWhatsAppSender` now asks `WhatsAppUsageService.admit` before every message (category from the business's template list, else `meno.whatsapp.default-category`; cost = the rate in force that day, 0 when none entered) and `record`s it (SENT or FAILED). A message over the month's cap (messages and/or cost, India calendar month) is not sent and is recorded BLOCKED. The owner is told once at the alert percent and once at the cap (`WHATSAPP_CAP` notification to holders of `notification.whatsapp.view`). `OutgoingWhatsApp` has an optional `branchId` (stock requests pass it; other callers show as "No branch").
- API `/api/v1/whatsapp-usage`: `GET ?month=YYYY-MM` (totals, by category / branch / template, cap state), `/messages`, `/templates` (CRUD, If-Match), `/rates` (GET, PUT effective-dated), `PUT /cap` (first save without If-Match). All audited (`WHATSAPP_USAGE`).
- Rates are the business's own: the published India per-message rates disagree between sources (RESEARCHED_ANSWERS.md, confidence C), so none is seeded and the page says when messages went out without a rate. Template status is recorded by the business; a real provider adapter (the WhatsApp Business Platform) would update it and is the only part outside the repo.
- Not built: a pull of template status and billing from Meta (needs the provider account), per-branch caps, a cost export.
- `/api/v1/whatsapp-connection`: each business's Meta Cloud API connection (ADM-01 for WhatsApp), delivery reports on `/api/v1/public/whatsapp/{id}` (signed). The connection comes before `meno.whatsapp.provider`.

## Two ways to send WhatsApp (ADR-0032, `V202612304200`)
- Each business picks `CLOUD_API` (Meta, default) or `LINKED_DEVICE` (its own phone, unofficial) with `PUT /api/v1/whatsapp-provider`. `ConfiguredWhatsAppSender` routes; a business that chose the phone never falls back to another way.
- `WhatsAppLinkedDeviceService` + `WhatsAppGatewayClient` talk to `apps/whatsapp-gateway`; reports come back signed (HMAC, 5 minute window) on `/api/v1/public/whatsapp-gateway/{id}`. Off unless `meno.whatsapp.gateway.url` and a 32+ character `secret` are set.
- The phone path sends `whatsapp_template.body`, costs 0, obeys the monthly cap and its own daily limit.
- `WhatsAppMediaRouter` is the one `WhatsAppMedia`: ids starting `linked:` come from the gateway.
- **Template library** (`V202612304300`, `whatsapp_library_template`, platform list): `GET/POST /api/v1/whatsapp-usage/library` copies wording into the business's templates, never over its own. A new WhatsApp send needs a library row and a row in `docs/product/WHATSAPP_MESSAGES.md`.
- PDF attachments: `OutgoingWhatsApp.with(Document)`. Linked phone: the gateway takes `document {fileName, data}` and sends it with the text as caption. Cloud API: uploaded to `/{phone}/media` and sent as the template's document header; a 400 (no such header) is retried without it. `BillDocuments` (implemented by `sales`) makes a posted bill's PDF for the bill share and payment reminders; the statement attaches its own.

## Built: push to phones (MF-07, 02-01-2027, `V202701021800`)
- `push_phone` (one row per signed-in phone, tied to the sign-in by `session_id` = the refresh token's family, claim `sid` in the access token) and the platform list `push_text` (kind, title; `OTHER` for a kind without a row).
- `/api/v1/push-phone`: `GET` (`available`, `registered`), `PUT` `{ token, platform }`, `DELETE`. No permission: it is your own phone. An access token without `sid` (support session, API key, practice copy, or from before this) gets 401. Registering takes the phone from whoever had it, in any business.
- `InAppNotifier.notify` hands each delivered notice to `PushService.after`, so the person's choices (ADM-04) already apply. After commit, away from the caller's thread: one push per person and kind for the whole transaction. A failure is logged, never thrown; the notice is in the centre anyway.
- **What it says** comes from `push_text` only, never from the notice: it shows on a locked phone and passes through the provider. A new kind of notice needs a row there. Never a name, medicine, bill or amount; a CHECK refuses digits.
- A phone goes when: its person signs out (`PushPhones.sessionEnded`, called by auth), its session no longer stands at the next push (`LiveSessions`, answered by auth: signed out everywhere, password reset, ended by an admin, expired), or the provider says the app is gone (at once, or in the receipt `readReceipts` asks for after 15 minutes).
- Port `api.PushSender`, adapter `ConfiguredPushSender`: `meno.push.provider` `none` (default) or `expo` with `MENO_PUSH_EXPO_ACCESS_TOKEN`. Tested against a stub, never the real service. The Expo account with the Apple and Google keys is outside the repo.
- Not audited: which phone gets a push is the person's own setting and is sent again at each start; the sign-in itself is audited.
