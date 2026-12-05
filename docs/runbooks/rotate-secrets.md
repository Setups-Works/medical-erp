# Runbook — Secrets Management & Rotation (SEC-04)

> **Owner:** Nitheesh (Infra) & Jeeva (Backend) · **Related:** [SECURITY.md](../security/SECURITY.md), [setup-keyvault.sh](../../infrastructure/azure/setup-keyvault.sh), [setup-oidc.sh](../../infrastructure/azure/setup-oidc.sh)

## 1. Where secrets live

- **Azure Key Vault** (`kv-meno-staging`, `kv-meno-prod`) is the single source of truth for all runtime secrets.
- **Zero secrets on disk or in git**:
  - Azure App Service (`meno-api-staging`, `meno-api-production`) reads secrets via System-Assigned Managed Identity using `@Microsoft.KeyVault(VaultName=...;SecretName=...)` references — never plaintext App Settings.
  - GitHub Actions deploys via **OIDC** (`setup-oidc.sh`) with zero long-lived cloud passwords.
  - Every PR is scanned by **gitleaks** in CI (`.github/workflows/ci.yml` + `.gitleaks.toml`).
- **Short-lived DB credentials**:
  - Target state on Azure Database for PostgreSQL: **Microsoft Entra ID (Managed Identity)** token authentication (1-hour short-lived tokens, no static DB password).
  - While using PostgreSQL role passwords on VM/App Service: rotate on a 90-day cadence using the dual-role / staged Key Vault swap below.

## 2. Rotation schedule

| Secret | Key Vault secret name | Rotation interval | Overlap / zero-downtime method |
|---|---|---|---|
| PostgreSQL app password (`meno_app`) | `db-password` | **90 days** (or 1 h Entra token) | Create `meno_app_next` (or update in maintenance window), update Key Vault secret, restart App Service, drop old credential |
| Redis password | `redis-password` | **90 days** | Dual-password ACL (`ACL SETUSER` both old + new) → update Key Vault → restart API → remove old password |
| JWT ES256 signing keypair | `jwt-private-key` / `jwt-public-key` | **180 days** | Publish new public key under new `kid` first, wait 15 min (max access-token TTL), switch signing key to new `kid`, retire old public key after 24 h |
| SMTP / SMS / GSTIN / Groq API keys | `smtp-password`, `sms-api-key`, `gstin-api-key`, `groq-api-key` | **90–180 days** | Issue new key in provider console → update Key Vault → restart App Service → revoke old key |
| License Ed25519 key & HMAC pepper | `license-signing-key`, `license-hmac-pepper` | **365 days** | Keep previous `kid` / pepper for verification during grace window (`LICENSING.md`) |
| **Any secret after suspected exposure** | Affected secret | **Immediate (< 1 h)** | Rotate immediately, revoke old credential, follow [security-incident.md](security-incident.md) |

## 3. Step-by-step rotation (Azure Key Vault + App Service)

1. **Create a new version in Key Vault** (never overwrite without keeping the old value until verified):
   ```bash
   az keyvault secret set --vault-name kv-meno-prod --name <secret-name> --value "<new-value>"
   ```
2. **Trigger App Service to pick up the new Key Vault version** (App Service caches `@Microsoft.KeyVault(...)` references for up to 24 h unless restarted or refreshed):
   ```bash
   az webapp config appsettings set -g nitheesh_group -n meno-api-production --settings KEYVAULT_REFRESH_AT="$(date -u +%FT%TZ)" -o none
   az webapp restart -g nitheesh_group -n meno-api-production
   ```
3. **Verify health**:
   ```bash
   curl -fsS https://api.meno.example/actuator/health
   ```
4. **Revoke the old credential** in the provider / database and record the rotation date in the ops log.

## 4. Rollback

If the new secret fails healthcheck:
1. Point the App Service Key Vault reference to the previous secret version URI (`@Microsoft.KeyVault(SecretUri=https://<vault>.vault.azure.net/secrets/<name>/<previous-version-id>)`) or re-set the previous version as latest in Key Vault.
2. Restart the App Service (`az webapp restart`) and re-check `/actuator/health`.
