#!/usr/bin/env bash
# Create the encryption keys the API needs before it can store bank accounts, PAN, prescriptions, audit signatures and
# license keys. Without them those screens answer 503 "Secure … storage isn't set up".
# A person runs this; agents never do. Values are random, never printed for an App Service, and never in git.
#
#   infrastructure/azure/setup-encryption-keys.sh check meno-api-staging   # which are missing (changes nothing)
#   infrastructure/azure/setup-encryption-keys.sh apply meno-api-staging   # create ONLY the missing ones (restarts the app)
#   infrastructure/azure/setup-encryption-keys.sh print                    # new keys as .env lines, for a laptop
#
# It never changes a key that exists: replacing one makes everything already encrypted with it unreadable.
# Rollback: delete the settings it added, but only while nothing has been saved with them.
# After `apply`, copy the new values from the portal into the team's password manager or Key Vault: a lost key means
# lost data. Rotation: docs/security/SECURITY.md.
set -euo pipefail

RG=${RG:-nitheesh_group}
MODE=${1:-}
APP=${2:-}

# "<keyring setting> <key-id setting> <key-id prefix>": each purpose has its own key.
RINGS="MENO_PAYMENT_VAULT_KEYRING MENO_PAYMENT_VAULT_KEY_ID bank
MENO_SECURITY_VAULT_KEYRING MENO_SECURITY_VAULT_KEY_ID field
MENO_COMPLIANCE_VAULT_KEYRING MENO_COMPLIANCE_VAULT_KEY_ID patient
MENO_AUDIT_KEYRING MENO_AUDIT_KEY_ID audit"
PEPPER=MENO_LICENSE_KEY_PEPPER

usage() {
  echo "Usage: $0 check|apply <app-service-name>  |  $0 print" >&2
  exit 2
}

case "$MODE" in
  print) existing="" ;;
  check | apply)
    [ -n "$APP" ] || usage
    # Names only: the values never reach this terminal. An empty setting counts as missing.
    existing=$(az webapp config appsettings list -g "$RG" -n "$APP" --query "[?value!=''].name" -o tsv)
    ;;
  *) usage ;;
esac

has() { printf '%s\n' "$existing" | tr -d '\r' | grep -qx "$1"; }

names=()
values=()
add() {
  names+=("$1")
  values+=("$2")
}

half=0
stamp=$(date +%Y%m%d%H%M%S)
while read -r ring id prefix; do
  if has "$ring" && has "$id"; then
    echo "✓ $ring is set" >&2
  elif has "$ring" || has "$id"; then
    echo "✗ Only one of $ring and $id is set. Fix it by hand; it is left alone here." >&2
    half=1
  else
    [ "$MODE" = print ] || echo "• $ring is missing" >&2
    # A dated id, so a key that was removed earlier can be put back beside this one.
    add "$ring" "$prefix-$stamp:$(openssl rand -base64 32)"
    add "$id" "$prefix-$stamp"
  fi
done <<< "$RINGS"

if has "$PEPPER"; then
  echo "✓ $PEPPER is set" >&2
else
  [ "$MODE" = print ] || echo "• $PEPPER is missing" >&2
  add "$PEPPER" "$(openssl rand -base64 32)"
fi

if [ "$MODE" = print ]; then
  for i in "${!names[@]}"; do echo "${names[$i]}=${values[$i]}"; done
  exit 0
fi

if [ "${#names[@]}" -eq 0 ]; then
  [ "$half" -eq 0 ] && echo "Nothing is missing on $APP."
  exit "$half"
fi

if [ "$MODE" = check ]; then
  echo "Nothing was changed. Run '$0 apply $APP' to create the missing ones."
  exit "$half"
fi

# Through a private file, so the keys never appear in the process list or the shell history.
umask 077
file=$(mktemp)
trap 'rm -f "$file"' EXIT
{
  echo "["
  for i in "${!names[@]}"; do
    [ "$i" -eq 0 ] || echo ","
    printf '{"name":"%s","value":"%s","slotSetting":false}' "${names[$i]}" "${values[$i]}"
  done
  echo "]"
} > "$file"
az webapp config appsettings set -g "$RG" -n "$APP" --settings "@$file" -o none
echo "Created on $APP: ${names[*]}"
echo "The app is restarting. Now back up these values from the portal: a lost key means lost data."
exit "$half"
