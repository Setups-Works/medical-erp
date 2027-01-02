# Observability: metrics, logs, dashboards

Hub #137 and #375. Config: `infrastructure/monitoring/`, overlay `docker-compose.observability.yml`.

## Start it locally
```
docker compose -f docker-compose.yml -f docker-compose.observability.yml --profile api up -d
```
Set `GRAFANA_ADMIN_PASSWORD` in `.env`. Grafana: http://localhost:3000 (folder Marunthagam: API, JVM, database pool dashboards; Loki for logs). Prometheus: http://localhost:9090 (alerts in `alerts.yml`).

## How the API exposes metrics
The default build exposes only `health` and `info` on the public port, as before. The overlay sets `MANAGEMENT_SERVER_PORT=8081` and adds `prometheus` to the exposed endpoints. With a separate management port **every** actuator endpoint (health too) moves to 8081, which is never published to the host; only Prometheus inside the compose network scrapes it. `SecurityConfig` opens `/actuator/prometheus` only when a separate management port is configured. Do not set a management port on App Service, where the public health check must stay on the main port.

## Alerts
ApiDown, HighErrorRate (5xx above 5%), SlowRequests (p95 above 2 s), DbPoolExhausted, HeapAlmostFull. Nothing routes them anywhere yet: add an Alertmanager receiver (email or WhatsApp) once the on-call route is decided.

## Logs
Promtail ships logs of containers labelled `meno.logs=true` to Loki (14 days). Never log secrets or patient data (AGENTS.md); that rule is not enforced by this stack.

## Sentry (not set up)
The phone app is ready for it: it sends crash reports once its DSN is set ([mobile-release.md](mobile-release.md)). The API and the web are not.

Sentry projects need a Sentry account and DSNs, which only the owner can create. Add `SENTRY_DSN` to the environment files and the SDK in a follow-up; no DSN belongs in git.

## Verified and not verified
Verified: `PrometheusMetricsIntegrationTest` (scrape on the management port with JVM, HTTP and pool metrics, public port never serves it); `promtool check config` and `check rules`; Loki and Promtail config checks; dashboard JSON parses; `docker compose config`.
Not verified: dashboards rendering with live data in Grafana, Promtail reading real container logs, alert delivery, and production or Azure use.
