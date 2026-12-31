#!/usr/bin/env bash
# Hosts apps/whatsapp-gateway (ADR-0032) on an existing Linux App Service plan, beside the API. Needs `az login`.
#   ./setup-whatsapp-gateway.sh            create the app (first time) and deploy the code
#   ./setup-whatsapp-gateway.sh secrets    give the gateway and the API their secrets (restarts both)
# Override with RG, PLAN, APP, API_APP. Secrets are generated here and never printed.
set -euo pipefail

RG="${RG:-nitheesh_group}"
PLAN="${PLAN:-untitled-ws-free-f1}"
APP="${APP:-meno-whatsapp-gateway}"
API_APP="${API_APP:-meno-api-staging}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"

host() { az webapp show -g "$RG" -n "$1" --query defaultHostName -o tsv; }
setting() { az webapp config appsettings list -g "$RG" -n "$APP" --query "[?name=='$1'].value" -o tsv; }
put() { local app="$1"; shift; az webapp config appsettings set -g "$RG" -n "$app" --settings "$@" -o none; }

deploy() {
  if ! az webapp show -g "$RG" -n "$APP" -o none 2>/dev/null; then
    az webapp create -g "$RG" -p "$PLAN" -n "$APP" --runtime "NODE:22-lts" --https-only true -o none
  fi
  # One instance only: the sessions are on its disk (/home survives restarts) and its queue is in memory.
  az webapp config set -g "$RG" -n "$APP" --always-on true --min-tls-version 1.2 --ftps-state Disabled \
    --startup-file "node dist/main.js" --generic-configurations '{"healthCheckPath":"/health"}' -o none
  put "$APP" "MENO_API_URL=https://$(host "$API_APP")" MENO_WHATSAPP_DATA_DIR=/home/data/whatsapp \
    SCM_DO_BUILD_DURING_DEPLOYMENT=false

  work="$(mktemp -d)"
  trap 'rm -rf "$work"' EXIT
  (cd "$ROOT" && pnpm --filter @marunthagam/whatsapp-gateway build &&
    pnpm --filter @marunthagam/whatsapp-gateway deploy --prod --legacy --config.node-linker=hoisted "$work/app")
  cp -R "$ROOT/apps/whatsapp-gateway/dist" "$work/app/"
  (cd "$work/app" && zip -qr ../app.zip package.json dist node_modules)
  az webapp deploy -g "$RG" -n "$APP" --src-path "$work/app.zip" --type zip --track-status false -o none
  echo "Deployed to https://$(host "$APP")"
}

secrets() {
  # Keep existing values: a new session key would unlink every phone.
  secret="$(setting MENO_WHATSAPP_GATEWAY_SECRET)"
  key="$(setting MENO_WHATSAPP_SESSION_KEY)"
  [ -n "$secret" ] || secret="$(openssl rand -hex 32)"
  [ -n "$key" ] || key="$(openssl rand -base64 32)"
  put "$APP" "MENO_WHATSAPP_GATEWAY_SECRET=$secret" "MENO_WHATSAPP_SESSION_KEY=$key"
  put "$API_APP" "MENO_WHATSAPP_GATEWAY_URL=https://$(host "$APP")" "MENO_WHATSAPP_GATEWAY_SECRET=$secret"
  echo "Secrets set. Gateway health: https://$(host "$APP")/health"
}

case "${1:-deploy}" in
  deploy) deploy ;;
  secrets) secrets ;;
  *) echo "Usage: $0 [secrets]" >&2; exit 2 ;;
esac
