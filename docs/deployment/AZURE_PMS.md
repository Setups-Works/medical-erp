# Marunthagam Hub (PMS) on Azure App Service

Marunthagam Hub (`project-management/`) is the team's project tracker. It runs on Vercel today. This runbook moves it to
Azure App Service. **Deploy:** `.github/workflows/deploy-pms.yml` (push to `develop` touching the Hub, or run it by
hand). **Owner:** Nitheesh. Keep Vercel running until step 7 says it's safe to switch off.

## What it needs

| Need | Why |
|---|---|
| Linux App Service, **Node 22**, one instance | Live updates use an in-process event bus (`src/lib/events.ts`); a second instance would split them |
| **Always On** (B1 or higher) | Live updates are a long-lived stream (`/api/events`); F1 sleeps and has a 60 CPU-minute daily cap |
| The **shared B1 plan** `untitled-ws-free-f1` | No extra cost: the Hub runs next to `meno-api-staging` (and `meno-api-production`, stopped until the first release). That plan already runs at 96–100 % CPU at times (AZURE_APP_SERVICE.md), so API restarts and Hub pages can slow each other down. If that hurts, move the Hub to its own plan (`az webapp update -g $RG -n $APP --set serverFarmId=<new plan id>` after creating one) |
| MongoDB Atlas allows the app's outbound IPs | Atlas allows only listed IPs |

## One-time setup (Azure CLI, about 15 minutes)

Run these yourself (agents don't change Azure). Names below are suggestions.

```bash
RG=nitheesh_group
PLAN=untitled-ws-free-f1    # the existing B1 plan (Linux) shared with marunthagam-api
APP=meno-pms                # becomes https://meno-pms.azurewebsites.net (must be globally unique)

# 1. App on the existing plan (Linux, Node 22). No new plan, no extra cost.
az webapp create -g $RG -p $PLAN -n $APP --runtime "NODE:22-lts"

# 2. Runtime: start the packaged server, no rebuild on deploy, always on, HTTPS only, one instance
az webapp config set -g $RG -n $APP --startup-file "node server.js" --always-on true --min-tls-version 1.2 --ftps-state Disabled
az webapp update -g $RG -n $APP --https-only true
az webapp config appsettings set -g $RG -n $APP --settings \
  SCM_DO_BUILD_DURING_DEPLOYMENT=false HOSTNAME=0.0.0.0 NODE_ENV=production \
  HUB_PUBLIC_URL=https://$APP.azurewebsites.net

# 3. Secrets: same names as project-management/.env.production.example. Type them, don't paste into history.
read -rs MONGO && az webapp config appsettings set -g $RG -n $APP --settings MONGODB_URI="$MONGO" >/dev/null && unset MONGO
az webapp config appsettings set -g $RG -n $APP --settings HUB_SESSION_SECRET="$(openssl rand -base64 48)" >/dev/null
#    Copy the rest from Vercel -> Project -> Settings -> Environment Variables:
#    HUB_TEAM_EMAILS, HUB_SMTP_HOST, HUB_SMTP_PORT, HUB_SMTP_USER, HUB_SMTP_PASSWORD, HUB_SMTP_FROM (SEED_DEFAULT_PASSWORD only if you seed)

# 4. MongoDB Atlas: allow the app's outbound IPs (Atlas -> Network Access -> Add IP Address, one per IP)
az webapp show -g $RG -n $APP --query possibleOutboundIpAddresses -o tsv | tr ',' '\n'
```

A new `HUB_SESSION_SECRET` signs everyone out once (they sign in again). To keep sessions, copy Vercel's value
instead.

## GitHub (Settings → Environments → New environment `pms`)

- Variable `AZURE_WEBAPP_NAME` = `meno-pms` (your `$APP`).
- Sign-in, either:
  - **OIDC (preferred):** variables `AZURE_CLIENT_ID`, `AZURE_TENANT_ID`, `AZURE_SUBSCRIPTION_ID`. Reuse the identity from
    `infrastructure/azure/setup-oidc.sh` and give it a federated credential for `environment:pms` plus the
    *Website Contributor* role on the new app.
  - **Fallback:** secret `AZURE_WEBAPP_PUBLISH_PROFILE` =
    `az webapp deployment list-publishing-profiles -g $RG -n $APP --xml`. On new apps, first turn on basic auth for SCM:
    `az resource update -g $RG -n scm --namespace Microsoft.Web --resource-type basicPublishingCredentialsPolicies --parent sites/$APP --set properties.allow=true`.

## First deploy and cut-over

5. Actions → **Deploy PMS** → *Run workflow* on `develop`. It builds, uploads and checks `/login` and one static
   file. Takes about 3–5 minutes.
6. Open `https://<app>.azurewebsites.net`, sign in, check a board, a task comment and live updates in two browsers.
   Run `npm run agent-task -- show <n>` from your machine to confirm the Atlas data is the same.
7. Point everyone at the new URL (or add a custom domain + managed certificate on the App Service). Then, in
   Vercel, disconnect the Git repository (Project → Settings → Git) so the two hosts don't drift. Delete the Vercel
   project only after a week without problems.

## Day to day

- **Deploys:** automatic on merge to `develop` when `project-management/**` or `docs/team/members/**` changes.
- **Logs:** App Service → Monitoring → Log stream, or `az webapp log tail -g $RG -n $APP`.
- **Rollback:** Actions → Deploy PMS → open the last good run → *Re-run all jobs*.
- **Stop auto-deploys:** disable the workflow in the Actions tab.
- **Cost:** nothing extra: the Hub shares the B1 plan the API already pays for. Watch the plan's CPU (App Service plan → Metrics → CPU Percentage); above ~90 % for long, give the Hub its own plan.
- **Removing it:** `az webapp delete -g $RG -n $APP` (never delete the plan: the API runs on it).
