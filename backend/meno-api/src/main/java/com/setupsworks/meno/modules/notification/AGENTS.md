# Module `notification` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P4–P5 · **Features:** NTF-01…05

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
- **Not built:** the evaluators that raise the alerts (low stock, near expiry, credit overdue, licence expiry, device not synced): each comes with the data it watches and calls `InAppNotifier`, reading its rule from `AlertRuleService` (a read facade is added then). Email, WhatsApp and SMS delivery (NTF-02..04), recipient choice, unread badge in the header, push.

## Purpose
In-app, email, WhatsApp, SMS notifications and alert rules.

## Owns tables
notification, notification_template, channel_config, alert_rule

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

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
