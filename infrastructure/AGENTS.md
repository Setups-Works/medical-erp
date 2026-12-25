# infrastructure — AGENTS.md

Owner: Jeeva. Approver: Nitheesh. Agents write files here; **humans apply them**. Read `docs/deployment/AZURE_DEPLOYMENT.md`.

```
docker/        api.Dockerfile (built: multi-stage, layered jar, non-root, healthcheck; CI builds + Trivy-scans it)
               web Dockerfile (build → nginx static): when apps/web has code
               compose overrides: compose.staging.yml, compose.prod.yml
nginx/         nginx.conf, conf.d/meno.conf, snippets/ (TLS, /api proxy, static web, security headers, rate limit zones, size limits); `test-config.sh` runs `nginx -t` in Docker (CI job "Nginx config")
azure/         Bicep: vm.bicep, postgres.bicep, storage.bicep, network.bicep, main.bicep + params per env
monitoring/    prometheus/ (scrape config, alert rules), grafana/dashboards/*.json, loki/ (+promtail)
backup/        pg_dump script, retention script, restore script, cron definitions
scripts/       VM bootstrap (docker, ufw, fail2ban, unattended-upgrades), deploy.sh, rollback.sh, smoke.sh
```

Built: `scripts/reset-staging.sh` + `reset-seed-tenants.sql` (retire synthetic seed tenants, keeps audit; runbook `docs/runbooks/reset-staging-data.md`), `monitoring/` (Prometheus, alerts, Loki, Promtail, Grafana dashboards) with `../docker-compose.observability.yml` (runbook `docs/runbooks/observability.md`), `backup/` (backup.sh, retention.py, restore.sh, cron; runbook `docs/runbooks/database-backup.md`), `../docker-compose.yml` (local stack), `docker/api.Dockerfile`, `docker/postgres/init-roles.sh`, `azure/setup-oidc.sh` (a person runs it), `azure/setup-encryption-keys.sh` (a person runs it: creates the missing encryption keys of an app, never replaces one), `azure/setup-whatsapp-gateway.sh` (the linked-phone gateway app, ADR-0032), `azure/waf.bicep` (Front Door WAF policy; written and built, never applied by an agent).
Hosting now: two App Services, jar deploy from `.github/workflows/deploy-api.yml` (ADR-0018, `docs/deployment/AZURE_APP_SERVICE.md`). `azure/` Bicep and the VM scripts are for the later VM setup (ADR-0005).

Rules: pin image versions; non-root containers; healthchecks everywhere; no secrets in files (use `.env` on the VM from GitHub Environments); every change has a rollback note and a runbook update in `docs/runbooks/`.
