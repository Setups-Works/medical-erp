# Multi-tenancy

## Model

```mermaid
erDiagram
    TENANT ||--o{ COMPANY : owns
    COMPANY ||--o{ BRANCH : has
    TENANT ||--o{ APP_USER : employs
    APP_USER }o--o{ BRANCH : "works at (user_branch)"
    BRANCH ||--o{ DEVICE : "registered counter PCs"
```

- **Tenant** = the paying business (one subscription). **Company** = a legal entity with its own GSTIN (a tenant may own a retail company and a wholesale company). **Branch** = a shop/warehouse with its own stock and number series.
- Edition (Retail / Wholesale / Both) is a property of the **company**; it toggles menus and endpoints via `EditionGuard`.

## Isolation — defence in depth

1. **Token:** JWT carries `tid` (tenant), `uid`, allowed `bid`s (branches). The active branch is chosen in the UI and sent as `X-Branch-Id`; the server checks it against the token's list.
2. **Request context:** `TenantContextFilter` puts tenant/branch in a request-scoped `TenantContext`. Nothing reads tenant from the body.
3. **Hibernate filter:** every tenant entity extends `TenantScopedEntity`; a filter adds `tenant_id = :tid` to every query automatically.
4. **PostgreSQL RLS:** the app connects as role `meno_app` (not owner). Each transaction runs `SET LOCAL app.tenant_id = '<uuid>'`; policies `USING (tenant_id = current_setting('app.tenant_id')::uuid)`. If code forgets a filter, the database still refuses.
5. **Tests:** `CrossTenantAccessTest` base class — every controller test creates two tenants and asserts 404 (not 403, to avoid leaking existence) for the other tenant's ids.
6. **Background jobs** iterate tenants explicitly and set the context per tenant. Never run a job "for all rows".

**Built (26-11-2026, Hub #7):** layers 2, 4 and 5. `security/TenantContext` + `TenantContextFilter` (tenant from the token); `TenantAwareDataSource` writes `app.tenant_id` and `app.rls_bypass` on every connection checkout (session-level `set_config`, always overwritten, so pooled connections never keep the previous tenant); policies `tenant_isolation` on every tenant table; the app runs as `meno_app` / `meno_<env>_app` (not owner, no BYPASSRLS) in tests too. The bypass flag is set only by `TenantContext.callAsSystem` around login, refresh, logout, sign-up, email-link verification and the first-owner bootstrap, outside their transactions. Layer 3 (Hibernate filter) is not built: repositories name the tenant explicitly. Tests: `RowLevelSecurityTest`, `CrossTenantSupport` (sign up two tenants), 404 checks in `OnboardingFlowIntegrationTest`.

## Platform (super-admin) access

Platform staff are a separate realm (ADR-0020): `platform_user`, their own login and a token with no tenant that only `/api/v1/platform/*` accepts. Today that realm reads no tenant data at all. When support access arrives, it will use a separate connection role with `BYPASSRLS`, only in `/api/v1/platform/*` endpoints, every call audited. Support staff impersonation requires the tenant admin's time-boxed consent. The consent record exists (`support_access_grant`, set-up help AUT-14, owner-only, immutable except revoke, expires by the database clock) and so does the tenant-readable `support_access_event` list, but nothing reads tenant data with a grant yet: no platform endpoint or connection role uses it.

## Future

If a tenant outgrows the shared DB: move it to a dedicated database with the same schema (routing datasource by `tid`). No code change beyond config — that's why we never hard-code cross-tenant joins.
