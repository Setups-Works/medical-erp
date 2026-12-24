# Module `developer` — AGENTS.md

**Owner:** Nitheesh · **QA:** Meyyarivu · **Features:** ADM-12, INT-05, INT-16 · **Decision:** ADR-0026

## Purpose
Lets other programs use a business's data: API keys, the token endpoint, the list of what a key may open, and webhooks.

## Owns tables
`api_client`, `api_client_usage` (tenant, RLS); `api_scope`, `api_scope_endpoint` (Marunthagam's list, no tenant). V202612302600. `webhook_endpoint`, `webhook_delivery` (tenant, RLS); `webhook_event_type` (Marunthagam's list). V202612302800.

## API keys (`/admin/api-keys`)
- `ApiKeyService` / `ApiKeyController` (`/api/v1/api-keys`): list with 30 days of use, make, change (If-Match), renew the secret, revoke. Permissions `developer.key.view` / `developer.key.manage` (OWNER).
- Only the SHA-256 of a secret is stored. The secret is in the answer of make and renew, nowhere else. After a renewal the old one works for `meno.developer.renewal-overlap` (24 h).
- `ApiTokenService` / `ApiTokenController` (`POST /api/v1/oauth/token`): client credentials, RFC 6749 answers and errors.
- `security.ApiClientFilter` + `ApiClientGate` guard every call of a key's token: still valid, allowed address, calls a minute, path of a scope. `PermissionChecker` answers from the scopes.

## Webhooks (`/admin/webhooks`)
- `WebhookEvents` listens to other modules' events and queues one `webhook_delivery` row per interested webhook, in the same transaction. It never sends.
- `WebhookDelivery` (every 5 s) claims due rows and sends them side by side. At least once, no order promised. Waits between tries: `meno.developer.webhook.retry-after`; after `stop-after` failed messages in a row the webhook is switched off with a reason. A test is tried once and doesn't count.
- A message carries ids and a path, never names or amounts: the receiver reads the record with an API key.
- Signature: `X-Meno-Signature: t=<unix>,v1=<hex HMAC-SHA256 of "t.body">`. The secret is sealed with the tenant vault (`WebhookVaultTask` re-wraps it on key rotation); without a vault key none can be added.
- `common.web.PublicUrlGuard` checks the address on save and before each try.
- To announce something new: add a row to `webhook_event_type` in a new migration and a listener in `WebhookEvents`. Sales returns are not announced: posting one publishes no event yet (`ReturnNoteEvents` covers rate-difference notes only).

## Developer portal (`/developers`, INT-16)
- `GET /api/v1/developer/openapi` (`PublicApiService`) serves `src/main/resources/developer/public-api.json`: the OpenAPI description of the calls in `api_scope_endpoint` and nothing else. `OpenApiExportTest` writes it (`PublicApiDocument`); commit it with your change, never edit it by hand.
- `GET /api/v1/webhooks/messages` lists the messages of all webhooks.
- `security.ApiIdempotency`: a write by a key that carries an `Idempotency-Key` happens once. Its first 2xx answer is kept 24 h in `api_client_request` (tenant, RLS, V202612302900) and replayed with `Idempotent-Replayed: true`; a refused call leaves the key free. It works for every write a key can make, so an endpoint needs nothing of its own.
- The sandbox is the practice copy (`identity`, PLT-38): keys made there reach practice data only.

## Rules
1. To open an endpoint to keys, add a row to `api_scope_endpoint` in a new migration. The scope must carry the permission that endpoint asks for.
2. Never open endpoints about people, permissions, security, prescriptions or health details.
3. An endpoint opened to keys is a public contract: only additive changes.

## Error codes
`DEVELOPER_KEY_NOT_FOUND`, `DEVELOPER_KEY_REVOKED`, `DEVELOPER_KEY_NAME_TAKEN`, `DEVELOPER_KEY_LIMIT`, `DEVELOPER_SCOPE_UNKNOWN`, `DEVELOPER_SCOPE_NOT_YOURS`, `DEVELOPER_RATE_INVALID`, `DEVELOPER_EXPIRY_PAST`, `DEVELOPER_ADDRESS_INVALID`. Webhooks: `DEVELOPER_WEBHOOK_NOT_FOUND`, `DEVELOPER_WEBHOOK_NAME_TAKEN`, `DEVELOPER_WEBHOOK_LIMIT`, `DEVELOPER_WEBHOOK_URL_INVALID`, `DEVELOPER_WEBHOOK_OFF`, `DEVELOPER_EVENT_UNKNOWN`, `DEVELOPER_MESSAGE_NOT_FOUND`. From the filter: `API_KEY_INACTIVE`, `API_ADDRESS_NOT_ALLOWED`, `API_RATE_LIMITED`, `API_SCOPE_MISSING`, `API_IDEMPOTENCY_KEY_INVALID`, `API_IDEMPOTENCY_KEY_REUSED` (422), `API_IDEMPOTENCY_IN_PROGRESS`, `API_BODY_TOO_LARGE`.

## Allowed dependencies
`audit::api`, `payment::api`, `purchase::api`, `sales::api`
