#!/usr/bin/env bash
# Provision Azure Key Vaults for staging and production and wire App Service Managed Identities (SEC-04).
# A person with Owner (or User Access Administrator + Contributor) runs this once; agents never run it.
# Rollback: remove Key Vault references from App Settings, then delete the vaults
# (`az keyvault delete -g nitheesh_group -n kv-meno-staging` / `kv-meno-prod`).
set -euo pipefail

RG=${RG:-nitheesh_group}
LOCATION=${LOCATION:-centralindia}
# "<vault-name>:<app-service-name>" pairs (bash 3 compatible for macOS).
PAIRS=${PAIRS:-"kv-meno-staging:meno-api-staging kv-meno-prod:meno-api-production"}

for pair in $PAIRS; do
  vault=${pair%%:*}
  app=${pair#*:}

  echo "→ Ensuring Key Vault $vault in $RG ($LOCATION) with RBAC + purge protection…"
  if ! az keyvault show -g "$RG" -n "$vault" -o none 2>/dev/null; then
    az keyvault create -g "$RG" -n "$vault" -l "$LOCATION" \
      --enable-rbac-authorization true \
      --enable-purge-protection true \
      -o none
  fi

  VAULT_ID=$(az keyvault show -g "$RG" -n "$vault" --query id -o tsv)

  echo "→ Enabling system-assigned managed identity on $app…"
  PRINCIPAL=$(az webapp identity assign -g "$RG" -n "$app" --query principalId -o tsv)

  echo "→ Granting 'Key Vault Secrets User' to $app ($PRINCIPAL) on $vault…"
  az role assignment create \
    --assignee-object-id "$PRINCIPAL" \
    --assignee-principal-type ServicePrincipal \
    --role "Key Vault Secrets User" \
    --scope "$VAULT_ID" \
    -o none || true

  echo "✓ $vault ↔ $app wired. Set secrets in Key Vault, then reference them in App Settings as:"
  echo "  @Microsoft.KeyVault(VaultName=$vault;SecretName=<secret-name>)"
done
