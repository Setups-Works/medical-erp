# marunthagam-api on Azure App Service (student setup)

Owner: Jeeva. Approver: Nitheesh. Decision: [ADR-0018](../decisions/0018-azure-app-service.md). Workflows: [`ci.yml`](../../.github/workflows/ci.yml), [`deploy-api.yml`](../../.github/workflows/deploy-api.yml).

```mermaid
flowchart LR
    pr[Pull request] -->|CI: Backend verify + API image scan| review[Review + merge]
    review -->|manual: Run workflow on develop| stg[GitHub Environment staging] --> appS["App Service (B1, Java 21)<br/>https://meno-api-staging.azurewebsites.net"]
    review -->|manual: Run workflow on main| prod[GitHub Environment production] --> appP["App Service (B1, Java 21)<br/>https://marunthagam-api-productionuction.azurewebsites.net"]
    appS --> pg[("PostgreSQL Flexible B1ms<br/>meno_staging · meno_prod")]
    appP --> pg
```

Deploys are **manual** (since 01-12-2026): merging does not deploy. Run **Actions → Deploy API → Run workflow** on `develop` or `main` when you want a release. Each boot takes several minutes on the shared Basic plan, so staging has `WEBSITES_CONTAINER_START_TIME_LIMIT=1800` (the default is 600 s).

| Branch | GitHub Environment | App Service | URL | Swagger |
|---|---|---|---|---|
| `develop` | `staging` | `meno-api-staging` | <https://meno-api-staging.azurewebsites.net> | <https://meno-api-staging.azurewebsites.net/swagger-ui.html> |
| `main` | `production` | `meno-api-production` | <https://meno-api-production.azurewebsites.net> | off (smoke test fails if it is on) |

## What exists (set up 26-11-2026)

| Resource | Name | Notes |
|---|---|---|
| Resource group | `nitheesh_group` (Central India) | Shared with Nitheesh's other apps; Marunthagam resources are tagged `project=meno` |
| App Service plan | `untitled-ws-free-f1` (despite the name: **Basic B2** on 24-12-2026, already paid) | Linux, 2 vCPU, 3.5 GB, shared with two other apps; no daily CPU quota, Always On |
| Web apps | `meno-api-staging`, `meno-api-production` | Java 21 SE, HTTPS only, TLS 1.2+, FTPS off, Always On, app settings filled (DB, JWT keys per env, bootstrap owner) |
| Retired | `rg-meno` with plan `asp-meno-free` (F1) and apps `marunthagam-api-stg` / `meno-api-prod` | **Delete by hand** (`az group delete -n rg-meno`): F1's 60 CPU minutes a day ran out during the first deploy and stopped both apps (QuotaExceeded) |
| PostgreSQL | `untitled-ws-pg-13oct26` in `nitheesh_group` (shared, B1ms, v16) | Databases `meno_staging`, `meno_prod` (created 26-11-2026); roles `meno_stg_owner` / `meno_stg_app`, `meno_prod_owner` / `meno_prod_app` (staging credentials cannot open the production database) |
| GitHub Environments | `staging` (branch `develop` only), `production` (branch `main` only) | `AZURE_WEBAPP_NAME` + `AZURE_WEBAPP_PUBLISH_PROFILE` until OIDC is switched on |

The steps below are what was done, so the setup can be repeated or rebuilt.

Every deploy: the full backend test suite on the exact commit, split over six parallel runners (`scripts/ci/backend-test-shard.sh`), while the jar is built and signed → both green → upload `app.jar` → restart → Flyway migrates → smoke test (`/actuator/health` is UP, login rejects an empty body with 400, production does not serve `/v3/api-docs`).

## What it costs

Everything here is on free tiers for an Azure for Students subscription. ⚠ Check each price in the portal before you create it: free offers change.

| Resource | SKU | Note |
|---|---|---|
| 2 × App Service (Linux) | on the existing **B1** plan | No extra cost (the plan is already paid). F1 was tried first and is not enough for Spring Boot: 60 CPU minutes a day, shared by every app on the plan |
| PostgreSQL Flexible Server | B1ms, 32 GB | 750 h a month free for 12 months on eligible student subscriptions. One server, two databases |
| Key Vault (optional) | Standard | Tiny per-operation cost; holds the JWT keys and DB passwords as references |

## One-time setup (a person does this, not an agent)

Names used: resource group `nitheesh_group`, plan `untitled-ws-free-f1` (B1), apps `meno-api-staging` / `meno-api-production` (the name becomes the URL). PostgreSQL reuses the existing server `untitled-ws-pg-13oct26` (the free 750 h cover one server).

### 1. PostgreSQL

Create **Azure Database for PostgreSQL – Flexible Server**, version 17, B1ms, public access. Then, as the admin user:

One pair of roles per environment (`<env>` = `stg` or `prod`), so staging credentials cannot open production:

```sql
create role meno_<env>_owner login password '<owner-password>';
create role meno_<env>_app   login password '<app-password>';
grant meno_<env>_owner to current_user;   -- the Azure admin is not a superuser
create database <meno_staging|meno_prod> owner meno_<env>_owner;
revoke connect on database <db> from public;
grant connect on database <db> to meno_<env>_owner, meno_<env>_app;
\connect <db>
-- Azure does not give the database owner the public schema: without this Flyway fails with
-- "permission denied for schema public" (seen on the first staging deploy, 26-11-2026).
alter schema public owner to meno_<env>_owner;
grant usage on schema public to meno_<env>_app;
alter default privileges for role meno_<env>_owner in schema public grant select, insert, update, delete on tables to meno_<env>_app;
alter default privileges for role meno_<env>_owner in schema public grant usage, select on sequences to meno_<env>_app;
``` Firewall: add each App Service's **outbound IP addresses** (app → Networking → Outbound addresses). Avoid "Allow public access from any Azure service" (it lets every Azure customer try your login).

### 2. The two App Services

Portal → Create → Web App: **Publish: Code**, **Runtime stack: Java 21**, **Java web server stack: Java SE (Embedded Web Server)**, **OS: Linux**, region Central India, pricing plan: the existing Basic plan (an app can only use a plan in its own resource group). Do it twice (staging, production). Then on each app:

- Settings → Configuration → General settings: **SCM Basic Auth Publishing Credentials: On** (the publish profile needs it), HTTPS only: On, minimum TLS 1.2.
- Settings → Environment variables → App settings: the table below.
- Overview → **Download publish profile** (keep the file private; it is a deploy password).

| App setting | staging | production | Secret |
|---|---|---|---|
| `SERVER_PORT` | `80` | `80` | no (App Service Java SE routes traffic to port 80) |
| `JAVA_OPTS` | `-Xms128m -Xmx384m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC -XX:TieredStopAtLevel=1` | same | no (apps share the plan's memory; capped heap, faster start. Keep Metaspace at 256m or more: at 160m the API crashed with `OutOfMemoryError: Metaspace` on 24-12-2026) |
| `SPRING_PROFILES_ACTIVE` | `staging` | `prod` | no |
| `TZ` | `Asia/Kolkata` | `Asia/Kolkata` | no |
| `MENO_DB_URL` | `jdbc:postgresql://untitled-ws-pg-13oct26.postgres.database.azure.com:5432/meno_staging?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory` | same with `meno_prod` | no |
| `MENO_DB_USER` / `MENO_DB_PASSWORD` | `meno_stg_app` / … | `meno_prod_app` / … | password yes |
| `MENO_FLYWAY_USER` / `MENO_FLYWAY_PASSWORD` | `meno_stg_owner` / … | `meno_prod_owner` / … | password yes |
| `MENO_DB_POOL_SIZE` | `5` | `5` | no (B1ms has few connections, shared by both apps) |
| `MENO_JWT_ISSUER` | `https://<staging-app>.azurewebsites.net` | `https://<prod-app>.azurewebsites.net` | no |
| `MENO_JWT_KID` | `meno-staging-1` | `meno-prod-1` | no |
| `MENO_JWT_PRIVATE_KEY` | PEM text of `jwt_private.pem` | a **different** key | **yes** |
| `MENO_JWT_PUBLIC_KEY` | PEM text of `jwt_public.pem` | matching public key | no |
| `MENO_COOKIE_SECURE` | `true` | `true` | no |
| `MENO_API_DOCS_ENABLED` | `false` (turned off 24-12-2026: building `/v3/api-docs` ran the API out of Metaspace; use `contracts/openapi/marunthagam-api.yaml`) | `false` | no |
| `MENO_BOOTSTRAP_TENANT` / `_EMAIL` / `_PASSWORD` | first start only, then delete | first start only, then delete | password yes |
| `MENO_PLATFORM_BOOTSTRAP_EMAIL` / `_NAME` / `_PASSWORD` | first Marunthagam staff admin (ADR-0020): created on a start while `platform_user` is empty; password ≥ 12 characters or the API won't start; delete the password once signed in | same | password yes |
| `MENO_PAYMENT_VAULT_KEYRING` / `_KEY_ID` | bank account numbers; made by `setup-encryption-keys.sh` (below) | **different** keys | **yes** |
| `MENO_SECURITY_VAULT_KEYRING` / `_KEY_ID` | PAN, webhook secrets | same | **yes** |
| `MENO_COMPLIANCE_VAULT_KEYRING` / `_KEY_ID` | prescriptions, patient records | same | **yes** |
| `MENO_AUDIT_KEYRING` / `_KEY_ID` | signed audit anchors, audit streaming | same | **yes** |
| `MENO_LICENSE_KEY_PEPPER` | license key hashes | same | **yes** |
| `MENO_PINCODE_PROVIDER` | `postalpincode` (default; online lookup for PINs missing from the list, ADR-0021) | `postalpincode` | no |
| `MENO_IFSC_PROVIDER` | `razorpay` (default; online lookup for IFSCs missing from the list, ADR-0027) | `razorpay` | no |

Generate keys (once per environment, never commit them):

```bash
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out jwt_private.pem
openssl pkey -in jwt_private.pem -pubout -out jwt_public.pem
```

Paste the whole PEM (with the `-----BEGIN …-----` lines) into the app setting. If the portal flattens the newlines, that is fine: the API accepts spaces or `\n` in place of line breaks. Better: store secrets in Key Vault and set the app setting to `@Microsoft.KeyVault(SecretUri=…)`.

**Encryption keys.** Without them the API refuses to store the data (503, "Secure … storage isn't set up"). For each app, see what is missing, then create it:

```bash
infrastructure/azure/setup-encryption-keys.sh check meno-api-staging
infrastructure/azure/setup-encryption-keys.sh apply meno-api-staging
```

It only adds missing keys, never replaces one, and restarts the app. Back the new values up (password manager or Key Vault) straight away: a lost key means the data encrypted with it is lost. On a laptop, `setup-encryption-keys.sh print` writes the lines for `.env`.

All other `MENO_*` names and defaults: `infrastructure/env/.env.staging.example`, `.env.production.example`.

### 3. GitHub Environments

Repo → Settings → Environments → create `staging` and `production`. In each:

- Variable `AZURE_WEBAPP_NAME` = the app name (only the name, not the URL).
- Secret `AZURE_WEBAPP_PUBLISH_PROFILE` = the full XML of that app's publish profile.
- Deployment branches: `staging` → `develop` only; `production` → `main` only.
- `production` (recommended before real tenants): Required reviewers → Nitheesh, Jeeva. The deploy then waits for one click.

Or with the CLI (as a repo admin):

```bash
gh api -X PUT repos/Setups-Works/medical-erp/environments/staging
gh api -X PUT repos/Setups-Works/medical-erp/environments/production
gh variable set AZURE_WEBAPP_NAME --env staging    --body "<staging-app>"
gh variable set AZURE_WEBAPP_NAME --env production --body "<prod-app>"
gh secret set AZURE_WEBAPP_PUBLISH_PROFILE --env staging    < staging.PublishSettings
gh secret set AZURE_WEBAPP_PUBLISH_PROFILE --env production < prod.PublishSettings
```

### 3b. OIDC instead of the publish profile (SEC-08)

The workflow uses OIDC automatically once the Environment has `AZURE_CLIENT_ID`, `AZURE_TENANT_ID` and `AZURE_SUBSCRIPTION_ID`. Run once, as the subscription owner:

```bash
infrastructure/azure/setup-oidc.sh
```

It creates the managed identity `id-meno-github-deploy` (no app registration needed), trusts only this repo's `staging` / `production` Environments, gives it **Website Contributor** on the two apps only, deletes the publish-profile secrets and turns basic-auth publishing off.

### 4. Branch protection

Import `.github/rulesets/develop-and-main.json` (steps and what it enforces: `docs/security/SUPPLY_CHAIN.md`).

On `develop` and `main`, require the status checks **Backend verify**, **API image + scan**, **Frontend checks** and **CodeQL (java-kotlin)**.

### 5. First deploy

Actions → **Deploy API** → Run workflow on `develop` (or merge any backend change). The run page shows the URL. Open `https://<staging-app>.azurewebsites.net/swagger-ui.html`, sign in with the bootstrap owner, then remove the `MENO_BOOTSTRAP_*` settings.

## Day to day

- Merge to `develop` → staging updates in about 5 minutes. Merge `develop` → `main` (release PR) → production updates.
- Several merges in a row → only the newest commit deploys (older builds are cancelled). Most of a deploy is the JVM start on the shared B1: when the plan's CPU is at 100 % (four apps, 1 vCPU) Spring Boot takes 90 s to 7 min to start, so check plan CPU first when a deploy is slow.
- Something broke: [docs/runbooks/rollback.md](../runbooks/rollback.md). Normal procedure: [docs/runbooks/deploy.md](../runbooks/deploy.md).
- Logs: app → Monitoring → Log stream (or `az webapp log tail -n <app> -g nitheesh_group`).
- Always On is enabled, so there is no cold start; the smoke test still waits up to 10 minutes for the JVM and Flyway after a deploy.
