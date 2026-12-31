# Rebrand: MENO → Marunthagam

Status: **plan, not started** (2026-12-24). Counts are from `origin/develop` on that date.

## Names

| Use | Old | New |
|---|---|---|
| Product name (UI, docs, emails, prints) | MENO | Marunthagam |
| Short name | MENO | Marunthagam |
| Java package | `com.setupsworks.meno` | `com.setupsworks.marunthagam` |
| Backend folder / artifact | `backend/meno-api` | `backend/marunthagam-api` |
| npm scope | `@meno/*` | `@marunthagam/*` |

## Size

About 4,400 files mention "meno"; 2,611 files sit under the Java package folder.

## Phase 1: brand text

UI strings and translations, marketing site, email sender name, print footers, API docs text, Hub (`project-management`), `docs/`, `AGENTS.md` files, skills, generated guides (change the generator scripts in `scripts/docs/`, then regenerate).

## Phase 2: code names (one PR, scripted)

- Java package and folder, `MenoException`, `meno-api` folder and artifact, `@meno/*` scope, OpenAPI file and generated client.
- Paths that must follow: Dockerfiles, Compose, GitHub Actions, CODEOWNERS, Nginx, scripts, Hub `agent-task`.
- Run it in a quiet window. There are 43 remote branches not merged into `develop` and many local worktrees; each one that touches the backend will conflict. Merge or close them first.
- Done when `./mvnw verify` and `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:api && pnpm check:nav` pass.

## Keep as they are

Renaming these loses data, breaks sign-in or breaks a live deployment.

| Name | What a rename would break |
|---|---|
| Encryption labels `meno:sensitive-field:`, `meno:tenant-key:` | Stored protected fields could no longer be decrypted |
| `meno-audit:`, `meno-audit-anchor-v1` | Existing audit chain would fail verification |
| Applied Flyway migrations (53 mention MENO) | Checksum mismatch, the app refuses to start |
| Offline bill signature `meno-offline-bill/v1`, `.menobackup` files | Bills waiting to sync and old backups would be rejected |

## Change only with a migration step

| Name | Needed |
|---|---|
| Desktop `appId` `com.setupsworks.meno` and the internal name `MENO` (data folder, keystore entry) | New app identity and data folder: move the local database first, or unsynced bills are left behind. `productName` is Marunthagam since 31-12-2026 |
| Database `meno`, role `meno_app` | New forward migration plus a server change |
| `meno.*` setting keys | Keys stored in the database need a data migration; Spring property keys change with the config |
| `MENO_*` environment variables | Set the new names on every server and in CI before deploying |
| Cookies `meno_refresh`, `meno_sso`, JWT issuer and key id | Everyone is signed out once |
| `X-Meno-Device` header | Server accepts both names until all clients update |
| WhatsApp template names `meno_*` | New templates approved by the provider |
| Azure resources, `meno-*` hostnames, domains, problem-type URLs | New resources and domains must exist first |

## Open decisions

1. Phases 1 and 2 only, or also the second table above.
2. When the quiet window for Phase 2 is.
3. Which domain replaces the `meno.*` addresses.
