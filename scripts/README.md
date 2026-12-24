# scripts

Repo tooling (Node scripts unless noted). Planned for P1:

| Script | Owner | Purpose |
|---|---|---|
| `design/check-design.mjs` + `design/rules.mjs` | Meyyarivu | Design-language lint on added lines (DESIGN_LANGUAGE §13) |
| `gen-api.mjs` | Nitheesh | OpenAPI export (`-Pexport-openapi`) → `contracts/openapi/marunthagam-api.yaml` → `packages/api-client/src/generated` (`--skip-export`, `--check`) |
| `ci/backend-test-shard.sh` | Nitheesh | Lists the backend test classes of one shard; Deploy API runs the shards in parallel |
| `vectors-validate.mjs` | Ashok | JSON-schema check for `contracts/test-vectors` |
| `dev/seed-staging.mjs` + `dev/seed-staging.data.json` | Kamesh | Synthetic demo data for local/staging through the public API (24 items, 6 suppliers, 6 customers; no real data, no GSTIN). `node scripts/dev/seed-staging.mjs --api <url> [--dry-run]`; refuses a production-looking URL. `SeedDataIntegrationTest` posts the same file, so it stays valid. Batches follow when a receiving endpoint exists |
| `new-module.sh` | Nitheesh | Scaffold a backend module from the template |
