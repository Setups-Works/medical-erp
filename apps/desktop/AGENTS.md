# apps/desktop — AGENTS.md

Electron app for counter PCs (Windows first, macOS second). Wraps the `apps/web` static build and adds: offline SQLite store, sync engine, silent printing, barcode scanners, device registration and auto-update. Design: `docs/architecture/OFFLINE_SYNC.md`, ADR-0004.

Owners: Nitheesh (`src/main`, `src/offline`, `src/preload`), Jeeva (packaging, signing, updater feed), Meyyarivu (renderer UI lives in `apps/web`).

## Layout

```
src/
  main/            App lifecycle, windows, menus, deep links, single-instance lock, IPC handlers registration
  preload/         contextBridge exposing a NARROW typed API as window.meno (no Node in renderer)
  offline/
    db/            better-sqlite3 + SQLCipher connection, schema, migrations/ (numbered SQL)
    repositories/  Local reads/writes (items, batches, customers, outbox docs)
    sync/          Push/pull engine, backoff, cursors, conflict intake, status events
  devices/
    printer/       Thermal (ESC/POS) + A4/A5 via webContents.print; printer profiles per counter
    scanner/       HID scanner detection helpers (most scanners are keyboards)
  updater/         electron-updater wiring, channels (stable/beta), staged rollout
resources/icons/   App icons (generated from brand SVG)
tests/             Vitest for offline/sync logic; Playwright-Electron smoke (Ashok)
```

## What exists today (desktop shell, online only)

- `src/main/index.ts`: single window; loads the `apps/web` static export through a private `meno://app` origin (not `file://`), so `/_next/...` assets, deep links and refresh work like under Nginx. CSP set on every response; `contextIsolation`, `sandbox`, no Node in the renderer; external links go to the system browser; permission requests denied.
- `/api/*` on that origin is forwarded to meno-api (`src/main/config.ts`): `MENO_API_URL`, else `config.json` in the user-data folder (`{ "apiUrl": "https://…" }`), else `http://localhost:8080` (developers). The web build keeps `NEXT_PUBLIC_API_BASE_URL=""` (same origin). Never put secrets in the config.
- `src/main/menu.ts`: native menu; **Go** is generated from the web sidebar table (`scripts/build.mjs` writes `dist/nav.json` from `apps/web/src/config/nav.generated.ts`), live screens only. Clicking sends `meno:navigate`; `apps/web/src/components/DesktopBridge.tsx` routes it inside the SPA.
- `src/preload/index.ts`: `window.meno.app`, `window.meno.onNavigate` and `window.meno.print` (silent printing, `src/devices/printer/silentPrint.ts`).
- `src/updater/index.ts`: auto-update from GitHub Releases (`electron-updater`, checks at start and every 4 h, "Restart now / Later"; Help → Check for updates). Active only in the installed app. **macOS applies updates only to a signed + notarised app**: until a Developer ID certificate is added (secrets in `.github/workflows/desktop-release.yml`) Mac users install the new DMG by hand.
- Icon: `resources/icons/icon.svg` → `pnpm --filter desktop icons` regenerates `icon.png` / `icon.icns`.
- Installers: `pnpm --filter desktop dist` (after `pnpm --filter web build`) → `apps/desktop/release/` (.dmg/.zip, Windows .exe). CI: `.github/workflows/desktop-release.yml`; release = `git tag desktop-vX.Y.Z && git push origin desktop-vX.Y.Z` or `gh workflow run "Desktop release" -f version=X.Y.Z`; add `-f publish=false` for a test build.
- Auth pages (`AuthShell`) show a brand panel + vertically centred form from 1024 px up, one column below.
- Not yet (later phases): File / New / Help menus beyond the basics and permission-based menu filtering, SQLite + sync, printing, scanners, device registration, auto-update, code signing / notarisation (Jeeva), `packages/types/src/desktop.ts`.

Commands (repo root): `pnpm --filter web build` then `pnpm --filter desktop start`. Dev against `pnpm dev:web`: `pnpm --filter desktop dev` (`MENO_DESKTOP_DEV_URL`, ignored when packaged). Packaging copies `apps/web/out` to `resources/web`.

## Device bridge (DSK-05, part of SEC-09)

- `src/devices/vault.ts`: this computer's registration, encrypted by the OS keystore (`safeStorage`); nothing is written without a keystore. `window.meno.device.{get,set,wipe}`; the web `DeviceGuard` wipes and signs out when the server says the device is retired.
- Idle lock: `config.json` `idleLockMinutes` (default 15, 0 = off) or a locked screen sends `meno:idle-lock`; the web app signs out.
- Packaging fuses: asar only, asar integrity validation, no `runAsNode` / inspect arguments. Code signing needs the certificate secrets (outside the repo).
- SEC-02: `signing.ts` (Ed25519, key kept through the vault) and `outbox.ts` (signed bills, encrypted, removed only when the server answers): `window.meno.offline.{add,pending,remove}`.
- Not yet: the offline catalogue and pricing (DSK-02) and SQLCipher (local files are encrypted with the OS keystore instead).

## Rules

1. Security: `contextIsolation: true`, `nodeIntegration: false`, `sandbox: true`, strict CSP, no `remote`. Every IPC channel validates input with Zod.
2. The preload API is the contract: `window.meno.{local, sync, print, device, app}`; types in `packages/types/src/desktop.ts`. Changing it = PR reviewed by Nitheesh + Meyyarivu.
3. Local data is a **read-only snapshot + outbox**. Never edit reference data locally.
4. Every outbox document has a UUIDv7, device id and a local number from the device's series block.
5. All money maths through `@meno/billing-engine`.
6. Never log patient names, Rx details or tokens. Logs go to a rotating file + Sentry (scrubbed).
7. Sync engine must be idempotent and resumable after crash/power cut at any line (use SQLite transactions).

## Scope by phase

P4: online-only shell (window, printing, scanner, updater). P5: offline store + sync + device registration + status bar.
