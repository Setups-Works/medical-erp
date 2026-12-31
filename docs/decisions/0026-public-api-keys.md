# ADR-0026: Other programs use the ordinary API with a scoped key (ADM-12, INT-05, INT-16)

- Status: Proposed (becomes Accepted when Nitheesh changes this line)
- Date: 2026-12-23
- Deciders: Nitheesh

## Context
Businesses want their web shop, accountant's tool or distributor system to read and write Marunthagam data. ENTERPRISE_READINESS asks for OAuth 2.0 client credentials, a limit per client, idempotent writes and signed webhooks.

## Options considered
1. **A separate partner API** (`/api/v1/partner/...`) with its own shapes. The contract is small and stable, but every resource is written and tested twice.
2. **The ordinary endpoints, opened one by one.** A key gets scopes. Each scope lists the paths it opens and the permissions it carries.
3. **A static key in a header.** Simple for the caller, but the long-lived secret travels with every call.

## Decision (proposed)
Option 2, with OAuth client credentials.

- `POST /api/v1/oauth/token` exchanges the key for a token that lasts 15 minutes.
- `api_scope` and `api_scope_endpoint` hold the list. A path that isn't listed is closed to keys, whatever the permissions.
- `security.ApiClientFilter` checks the key in the database on every call, so revoking works at once. It also checks the address, the calls a minute and the path.
- A key acts for the person who made it: the same branches, never more permissions than that person had when making it. It stops when the person is deactivated.
- A write by a key may carry an `Idempotency-Key`; `security.ApiIdempotency` keeps the first 2xx answer for 24 hours and replays it.
- The new module `developer` depends on `audit::api`, and for the events webhooks announce on `sales::api`, `purchase::api` and `payment::api`. No module depends on it.

## Consequences
- Changing the answer of a listed endpoint changes the public API. The additive rule in API_GUIDELINES "Versioning" now matters to outsiders.
- The audit log shows the person with "(API key NAME)" in the summary.
- When someone who made keys leaves, their keys must be made again by someone else. The page says who made each key.
