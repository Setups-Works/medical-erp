# apps/desktop — AGENTS.md

Electron app for counter PCs (Windows first, macOS second). Wraps the `apps/web` static build and adds: offline SQLite store, sync engine, silent printing, barcode scanners, device registration and auto-update. Design: `docs/architecture/OFFLINE_SYNC.md`, ADR-0004.

Owners: Nitheesh (`src/main`, `src/offline`, `src/preload`), Jeeva (packaging, signing, updater feed), Meyyarivu (renderer UI lives in `apps/web`).

## Layout

```
src/
  main/            App lifecycle, windows, menus, deep links, single-instance lock, IPC handlers registration
  preload/         contextBridge exposing a NARROW typed API as window.meno (no Node in renderer)
  offline/
    db/            localDb.ts: the encrypted SQLite store (node:sqlite, ADR-0033)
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

- `src/main/index.ts`: single window; loads the `apps/web` static export through a private `meno://app` origin (not `file://`), so `/_next/...` assets, deep links and refresh work like under Nginx. CSP set on every response; `contextIsolation`, `sandbox`, no Node in the renderer; external links go to the system browser. What a page may load, open and ask for: `src/main/security.ts` (below).
- `/api/*` on that origin is forwarded to marunthagam-api (`src/main/config.ts`): `MENO_API_URL`, else `config.json` in the user-data folder (`{ "apiUrl": "https://…" }`), else `http://localhost:8080` (developers). The web build keeps `NEXT_PUBLIC_API_BASE_URL=""` (same origin). Never put secrets in the config.
- `src/main/menu.ts` + `menuTemplate.ts` (NAV-03): the web app sends the signed-in person's edition- and permission-filtered menu (`window.meno.menu.set`, validated in `parseMenuData`); **Go**, **New** and **Vouchers** (Tally's keys) come from it, File / Edit / View / Window / Help send `meno:command` (answered by `apps/web/src/components/layout/DesktopMenuSync.tsx`). `shortcut:<id>` commands (Save, Export, Sync now, Lock screen) run that shortcut on the open page. Signed out, no screen is named.
- `src/preload/index.ts`: `window.meno.app`, `window.meno.onNavigate` and `window.meno.print` (silent printing, `src/devices/printer/silentPrint.ts`).
- `src/updater/index.ts`: auto-update from GitHub Releases (`electron-updater`, checks at start and every 4 h, "Restart now / Later"; Help → Check for updates). Windows installs silently in the folder chosen the first time. A Mac app without a developer's signature replaces itself (`macSwap.ts`: unpacked beside the app, sealed and the same app id, swapped at quit, the old one put back if that fails), because macOS's own updater refuses it. That needs the app in a folder the person may write to (Applications); otherwise it offers the download page. Without a certificate macOS may ask for the keychain password after an update: "Always Allow".
- Icon: `resources/icons/icon.svg` → `pnpm --filter desktop icons` regenerates `icon.png` / `icon.icns`.
- Installers: `pnpm --filter desktop dist` (after `pnpm --filter web build`) → `apps/desktop/release/` (.dmg/.zip, Windows .exe). Releases: `.github/workflows/desktop-release.yml`, by hand only (Actions → Desktop release → Run workflow): choose the version bump, the server and whether to publish. The version counts up from the last `desktop-vX.Y.Z` release (`scripts/ci/next-desktop-version.sh`), so nothing is committed. Before a release `tests/smoke/update.mjs` lets an installed app update itself on both systems. The server's address is built in (`menoApiUrl` in the packaged `package.json`); `MENO_API_URL` and `config.json` win over it.
- Product name: Marunthagam. The internal name stays `MENO` (`app.setName`): it names the data folder and the keystore entry.
- Auth pages (`AuthShell`) show a brand panel + vertically centred form from 1024 px up, one column below.
- Not yet: code signing / notarisation (left out by the owner, 30-12-2026), `packages/types/src/desktop.ts`.

Commands (repo root): `pnpm --filter web build` then `pnpm --filter desktop start`. Dev against `pnpm dev:web`: `pnpm --filter desktop dev` (`MENO_DESKTOP_DEV_URL`, ignored when packaged). Packaging copies `apps/web/out` to `resources/web`.

## Speed and memory

`pnpm --filter desktop measure` (after `pnpm --filter web build`) starts the real app and prints start time, memory per process and processor use; `MEASURE_ARGS` compares Chromium switches. On an M-series Mac, sign-in page, 30-12-2026: ready in 2.4-2.8 s before and 1.4-1.8 s after, once the code cache is filled (second or third start); 270-285 MB in four processes; 0.1 % processor at rest.

- The `meno://` scheme has `codeCache`: Chromium keeps the compiled scripts. Files are read directly, not through a second `net.fetch`.
- The app opens from the session kept on this computer and the server confirms it meanwhile (ADR-0035, `keptSession` in `apps/web/src/features/auth/queries.ts`, `window.meno.session.kept`). There is no local web server on purpose: the files already come from the disk, and a port is a way in.
- The window shows at once in the page's colour (`dark` in `config.json` remembers which), and the connection to the API is prepared before the page asks.
- `pnpm --filter desktop journey` measures a signed-in person's waits (start, billing, page moves, memory, a start with no connection) against `tests/smoke/standIn.mjs`, the web app's mock handlers behind a real port. `smoke:kept` checks the kept session, an offline bill sent once, and the Tally keys.
- `electron-updater` loads 10 s after the window. The spell checker is off.
- View → **Light graphics** (`lightGraphics` in `config.json`) turns graphics acceleration off for old counter PCs with weak or faulty drivers. It saves about 15 MB and halves the wake-ups; scrolling then costs processor time, so it is off by default.
- Not done on purpose: `--in-process-gpu` saves about 55 MB, but a graphics driver crash would then close the counter.

## Web features that need the shell

The web pages arrive with the static build, so a new page needs nothing here. These did (audit of 30-12-2026):

- `src/main/security.ts`: `wasm-unsafe-eval` in the CSP, so a photo or scanned bill can be read (PUR-16); a link to one of the app's own pages opens another app window; the clipboard, notices and the camera (barcodes) are allowed for the app's own pages, everything else is refused, the microphone included.
- `src/main/webAddress.ts`: `window.meno.app.addresses()` gives the public web and API addresses. Bill QRs, shop links and webhook addresses use them through `apps/web/src/lib/publicAddress.ts`, never `window.location.origin` (that is `meno://app`). The web address is `MENO_WEB_URL`, else `webUrl` in `config.json`, set under Devices; without it a bill prints with no QR and the shop link says so.
- `src/main/signIn.ts` (PLT-33): single sign-on in its own sandboxed window without preload. It works when the API address set here is the one the identity provider sends people back to (`MENO_PUBLIC_API_URL`).
- `src/main/passkey.ts` (SEC-13): a passkey belongs to the web app's address, so the computer's browser opens the web app's `/passkey/` page and hands the answer back on `127.0.0.1` (one question at a time, a random state, three minutes). The page always answers the computer it is open on, so a link sent to someone else gives the sender nothing. It needs the web address; the sign-in page asks for it when it is missing.
- `src/main/closedAlerts.ts` + `alertWatch.ts` (NTF-01): alerts while every window is closed, off unless switched on under alert settings (`closedAlerts` in `config.json`). The window's memory is given back; the main process looks once a minute with the sign-in cookie. A window loads only after `beforeWindow()`: the cookie changes at each use, and an old one presented again ends the session. The computer left alone or locked signs the person out, as with an open window. It does not start with the computer.
- Not possible here: web push (no service worker), a Bluetooth receipt printer (printing goes through the operating system).
- `pnpm --filter desktop smoke` (after `pnpm --filter web build`) starts the real app against a stand-in API and checks all of this. It needs a screen, so CI does not run it.

## Offline backup and licence (DSK-06, LIC-07)

- `src/devices/backup.ts`: File → Export offline backup… writes the waiting signed bills to a passphrase-protected file (scrypt + AES-256-GCM); restore queues them again (the server checks signatures and duplicates).
- `src/devices/clock.ts`: the latest `Date` the API answered with, kept in the vault. The web app (`lib/offlineLicense.ts`) refuses a new offline bill when the clock was set back, the certificate is older than its lifetime, or the grace days have passed. An unreadable certificate does not restrict: the server enforces (ADR-0015).

## Label printer (INV-15)

`src/devices/hardware/label.ts`: `window.meno.hardware.printLabels({ width, height, bits, count })`. The web app (`features/catalog/labelRaster.ts`) draws one label in the printer's own dots (203 or 300 dpi), so bars are whole dots wide; the main process checks the size against the bytes and sends it as an ESC/POS raster image `count` times. Die-cut labels are fed to the next one with `GS FF`, a plain roll by lines or a cut. Set up under Devices, kept in `hardware.json`. The printer's language is chosen there too: ESC/POS, TSPL (a 0 bit is black; size and gap are sent with every job) or ZPL (hex fields of at most 99,999 bytes). Written from the TSC and Zebra manuals; not tried on physical hardware yet.

## Cash drawer and pole display (POS-13)

`src/devices/hardware/`: `window.meno.hardware.{get,set,openDrawer,display}`. Where they are plugged in is kept on the computer (`hardware.json`), validated in `config.ts`. Drawer: ESC/POS pulse to a network printer (port 9100) or a system printer (CUPS raw; on Windows the printer must be shared under its own name). Display: ESC/POS VFD frames to a serial port or the network. Set up under Devices; the counter opens the drawer after a cash bill on a counter marked "has cash drawer". Not tried on physical hardware yet.

## Device bridge (DSK-05, part of SEC-09)

- `src/devices/vault.ts`: this computer's registration, encrypted by the OS keystore (`safeStorage`); nothing is written without a keystore. `window.meno.device.{get,set,wipe}`; the web `DeviceGuard` wipes and signs out when the server says the device is retired.
- Idle lock: `config.json` `idleLockMinutes` (default 15, 0 = off) or a locked screen sends `meno:idle-lock`; the web app signs out.
- Packaging fuses: asar only, asar integrity validation, no `runAsNode` / inspect arguments. Code signing needs the certificate secrets (outside the repo).
- SEC-02: `signing.ts` (Ed25519, key kept through the vault) and `outbox.ts` (signed bills, encrypted, removed only when the server answers): `window.meno.offline.{add,pending,remove}`.
- DSK-02 (ADR-0033): `offlineStore.ts` keeps the branch copy (SQLite) and who is signed in (vault): `window.meno.catalogue.{save,apply,load,clear}` and `window.meno.session.{save,load,clear}`. Input is size- and shape-checked. Search, pricing and the sync loop live in `apps/web` (`features/pos/offline`, `features/offline`).
- ADR-0034: `offline.issue` signs a document, gives it the computer's next number and keeps it in one transaction; `held.{put,list,remove}` keeps bills on hold (not signed: they move no stock or money).
- `src/offline/db/localDb.ts`: `offline.db` holds the copy in parts and one row per waiting bill. Values are AES-256-GCM encrypted with a key the vault keeps. Each change is one transaction. A damaged file is put aside, never deleted; a busy one is left alone. The waiting bills are also kept in the older vault file, so an older version of the app, or this one after damage, still finds them. `node:sqlite` is experimental: run its tests and `smoke` at each Electron upgrade.

## Rules

1. Security: `contextIsolation: true`, `nodeIntegration: false`, `sandbox: true`, strict CSP, no `remote`. Every IPC channel validates input with Zod.
2. The preload API is the contract: `window.meno.{local, sync, print, device, app}`; types in `packages/types/src/desktop.ts`. Changing it = PR reviewed by Nitheesh + Meyyarivu.
3. Local data is a **read-only snapshot + outbox**. Never edit reference data locally.
4. Every outbox document has a UUIDv7, device id and a local number from the device's series block.
5. All money maths through `@marunthagam/billing-engine`.
6. Never log patient names, Rx details or tokens. Logs go to a rotating file + Sentry (scrubbed).
7. Sync engine must be idempotent and resumable after crash/power cut at any line (use SQLite transactions).

## Scope by phase

P4: online-only shell (window, printing, scanner, updater). P5: offline store + sync + device registration + status bar.
