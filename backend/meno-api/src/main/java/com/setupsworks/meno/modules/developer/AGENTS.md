# Module `developer` — AGENTS.md

**Owner:** Nitheesh · **QA:** Meyyarivu · **Features:** ADM-12, INT-05, INT-16 · **Decision:** ADR-0026

## Purpose
Lets other programs use a business's data: API keys, the token endpoint, and the list of what a key may open.

## Owns tables
`api_client`, `api_client_usage` (tenant, RLS); `api_scope`, `api_scope_endpoint` (MENO's list, no tenant). V202612302600.

## API keys (`/admin/api-keys`)
- `ApiKeyService` / `ApiKeyController` (`/api/v1/api-keys`): list with 30 days of use, make, change (If-Match), renew the secret, revoke. Permissions `developer.key.view` / `developer.key.manage` (OWNER).
- Only the SHA-256 of a secret is stored. The secret is in the answer of make and renew, nowhere else. After a renewal the old one works for `meno.developer.renewal-overlap` (24 h).
- `ApiTokenService` / `ApiTokenController` (`POST /api/v1/oauth/token`): client credentials, RFC 6749 answers and errors.
- `security.ApiClientFilter` + `ApiClientGate` guard every call of a key's token: still valid, allowed address, calls a minute, path of a scope. `PermissionChecker` answers from the scopes.

## Rules
1. To open an endpoint to keys, add a row to `api_scope_endpoint` in a new migration. The scope must carry the permission that endpoint asks for.
2. Never open endpoints about people, permissions, security, prescriptions or health details.
3. An endpoint opened to keys is a public contract: only additive changes.

## Error codes
`DEVELOPER_KEY_NOT_FOUND`, `DEVELOPER_KEY_REVOKED`, `DEVELOPER_KEY_NAME_TAKEN`, `DEVELOPER_KEY_LIMIT`, `DEVELOPER_SCOPE_UNKNOWN`, `DEVELOPER_SCOPE_NOT_YOURS`, `DEVELOPER_RATE_INVALID`, `DEVELOPER_EXPIRY_PAST`, `DEVELOPER_ADDRESS_INVALID`. From the filter: `API_KEY_INACTIVE`, `API_ADDRESS_NOT_ALLOWED`, `API_RATE_LIMITED`, `API_SCOPE_MISSING`.

## Allowed dependencies
`audit::api`
