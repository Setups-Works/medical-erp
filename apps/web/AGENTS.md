# apps/web — AGENTS.md

Next.js (App Router) built as a **static SPA** (`output: 'export'`). It is a client of `meno-api` only — **no API routes, no server actions, no server-side data fetching, no secrets** (ADR-0003). The same build runs inside the Electron desktop app.

Owners: Meyyarivu (foundation + transactional features), Nitheesh (admin, finance, licensing), Ashok (masters, parties, returns, compliance), Gokul (pricing, GST, dashboards, reports, CRM, delivery, channels). Split: `docs/team/OWNERSHIP_MATRIX.md`. Read `docs/design/DESIGN_LANGUAGE.md` before any UI work.

## Layout

```
src/
  app/
    (auth)/login, signup, forgot-password       Public routes
    (app)/layout.tsx                            App shell (sidebar, top bar, branch switcher)
    (app)/<area>/page.tsx                       Thin route → feature component
  components/
    layout/                                     Shell pieces (Sidebar, TopBar, Breadcrumb, SyncStatus)
    ui/                                         Re-exports/wrappers of @meno/ui only if app-specific
  features/<area>/
    components/                                 Screens and pieces for this area
    queries.ts                                  TanStack Query hooks (useItems, usePostInvoice…)
    schema.ts                                   Re-export/extend Zod schemas from @meno/validation
    shortcuts.ts                                Keyboard shortcuts (POS/grids)
    utils.ts                                    Pure logic (unit-tested)
  hooks/                                        Cross-feature hooks (useBranch, usePermission, useHotkeys)
  lib/
    api.ts                                      Configured @meno/api-client instance
    query/keys.ts                               Query key factory (append-only, sectioned by owner)
    datasource/                                 online (HTTP) vs local (Electron IPC) switch
    mocks/                                      MSW handlers for contract-first development
    format.ts                                   Re-exports formatMoney/formatDate from @meno/ui
  stores/                                       Small client state (Zustand): POS cart, UI prefs. NOT server data
  config/                                       Typed env (NEXT_PUBLIC_*), feature flags, nav.ts
  styles/                                       globals.css importing @meno/ui tokens
tests/unit/                                     Vitest
tests/e2e/                                      Playwright (Ashok; devs add happy paths). Runs against MSW mocks (`pnpm --filter web e2e`)
```

## Built so far (P1 auth + onboarding, 26-11-2026)

| Route | Screen | API |
|---|---|---|
| `/login` `/signup` `/verify` `/forgot-password` `/reset-password?token=` | `features/auth` | real meno-api (`/auth/login` with email or mobile, `/auth/logout-all`, `/auth/signup`, `/auth/signup/options`, `/auth/verification`, `/auth/verify-email[/resend]`, `/auth/password/forgot`, `/auth/password/reset`) |
| `/invite?token=` | `features/auth` `InviteScreen` | real meno-api (`GET /api/v1/invitations/{token}`, `POST …/accept`, public; signs in like login) |
| `/onboarding` + `business` `pharmacy` `licences` `branches` `books` `configuration` `go-live` | `features/onboarding` | real meno-api (`/api/v1/onboarding/*`, `/gstin-verifications/{gstin}`) |
| `/onboarding/team` | `features/onboarding` `TeamStep` | real meno-api (`/api/v1/team/options`, `/team/invitations`, `…/{id}/resend`, `…/{id}/revoke`); Zod `teamInvite` in `@meno/validation` |
| `/dashboard` | `features/dashboard` `DashboardScreen`: greeting, set-up progress until go-live (`tenancy.onboarding.view`), the screens you can open (from the menu), KPI placeholder until RPT-01 / DSH-08 | real meno-api (`/auth/me`, `/onboarding`) |
| `/dashboard/inventory` | `features/inventory` `InventoryDashboardScreen` (DSH-04): six tiles (Stock value, Low stock, Near expiry, Expired, Dead stock, Pending GRNs) in a responsive grid; a tile with no value shows a muted "Not available yet" and the server's reason, never 0; a value string is printed as sent; loading skeleton, friendly error with Try again, a permission notice on 403. Every tile is not available today (no batch, stock ledger or GRN tables yet) | real meno-api (`GET /api/v1/dashboard/inventory`); needs `inventory.dashboard.view` (OW BM IM) |
| `/admin/users` | `features/users` `UsersScreen` (+ `UserPanel`, shared `InviteForm` / `InvitationRow` also used by `TeamStep`) | real meno-api (`/api/v1/admin/users`, `…/options`, `…/{id}/access`, `…/{id}/deactivate`, `…/{id}/reactivate`, `/api/v1/team/*`); Zod `userAccess`; actions shown by permission (`hooks/usePermissions` → `/auth/me`) inside `features/admin` `AdminShell` (Users / Roles / Permissions tabs in the app shell) |
| `/admin/roles` | `features/admin` `RolesScreen` (+ `RoleEditor`, `NewRoleForm`) | real meno-api (`/api/v1/admin/roles`, `…/{code}`, `…/{code}/permissions`, `…/{code}/reset`, `DELETE …/{code}`, `/api/v1/admin/permissions`); Zod `roleForm` |
| `/admin/permissions` | `features/admin` `PermissionsScreen` (matrix: permissions × roles, sticky first column, search) | real meno-api (`/api/v1/admin/permissions`, `PUT`/`DELETE …/{permission}/roles/{role}`); not optimistic, a box ticks once saved |
| `/admin` (Settings home, PLT-13) | `features/settings` `SettingsHomeScreen`: "Administration" tiles to the admin pages that exist (Users, Roles, Permissions, Number series, GST configuration, Audit log), each shown by its view permission (`ADMIN_TILES` in `utils.ts`: add a line when a page ships); "Business settings" form built entirely from `GET /api/v1/settings` (groups, labels, help, BOOLEAN checkbox / INTEGER number with min-max / LIST select; the Zod schema is built from the definitions by `settingsForm`); Save sends only changed keys with `If-Match` = page version, a 409 shows "Someone changed these settings" with Reload, a problem's `field` shows under that setting; read-only without `tenancy.settings.manage`; "Discount limits per role" (one row and Save per role, empty = no cap, read-only without `identity.role.manage`, shown with `identity.role.view`) | real meno-api (`GET`/`PUT /api/v1/settings`, `GET /api/v1/admin/roles/discount-limits`, `PUT …/{code}/discount-limit` with `ifMatch`); needs `tenancy.settings.view` / `.manage`; Zod `discountLimitForm`, `settingsForm` |
| `/admin/number-series` | `features/admin` `NumberSeriesScreen` + `NumberSeriesForm`: how each document is numbered, one series per branch, document type and financial year (filters for branch, document type, year and status; server paging 50); each row shows the next number as it will print (AM/26-27/000001), a Locked badge once a number has been issued (prefix and digits then can't change); add and edit inline with a live preview and a "n of 16 characters" counter; made inactive not deleted; Esc closes the form; business owner only | real meno-api (`/api/v1/number-series`, `…/options`, `PUT …/{id}` with `ifMatch`); needs `tenancy.numbering.manage` (OW); Zod `numberSeriesForm` |
| `/gst/settings` (PAGES.md rows "GST configuration" and "Tax settings") | `features/gst` `GstSettingsScreen` in three tabs: **Registrations** (the company's GST registrations, read only: legal and trade name, GSTIN, registration type label, state "name (code)", PAN, Primary badge; changed in Company settings), **Tax rates** (rate, cess, valid from – to or "until further notice", "in use by n HSN codes", Active / Ended / Starts later in words; status filter; add inline; a saved rate is never edited, it gets an end date, "End date" per row) and **HSN rates** (search by HSN 2+ digits, tax-rate and status filters, add inline with the rate picked from the business's own rates, "End date" per row; add is off with a hint until a tax rate exists); a "Not built yet" block lists reverse charge, composition, rate-change roll-over and billing use. **No statutory value is shipped**: no default or example rate, no rate / state / type lists in code; the accountant records every rate. Esc closes a form, "/" focuses the HSN search; API errors (`TAX_*`) show under the field the problem names (`field`) or on top | real meno-api (`GET /api/v1/gst/registrations`, `GET`/`POST /api/v1/tax-rates`, `PUT …/{id}` end date with `ifMatch`, `GET`/`POST /api/v1/hsn-rates`, `PUT …/{id}`); every call, reads too, needs `taxation.settings.manage` (OW AC); Zod `taxRateForm`, `hsnRateForm`, `endDateForm`. Rules not yet confirmed by BA / CA (Prakalya). Mocks use synthetic placeholder percentages that are not real slabs |
| `/masters/items` | `features/catalog` `MedicinesScreen`: search ("/" focuses, Esc clears, 2+ letters), filters for manufacturer, dosage form, schedule (incl. "Not set yet") and status, server paging 50; two-line rows under 768 px | real meno-api (`/api/v1/items`, `…/options`); needs `catalog.item.view`. With `catalog.item.manage` a name opens Edit medicine. Mocks use synthetic medicines only (never DrugDB data) |
| `/masters/items/export` (PAGES.md "Medicine export", CAT-18) | `features/catalog` `ExportMedicinesScreen`: the Medicine list's filters (search 2+ letters, manufacturer, dosage form, schedule, status Active / Inactive / All, options from `/items/options`), the 14 file columns (same as the medicine import), a note that it is a CSV that opens in Excel (no .xlsx yet), **Download CSV**: fetched with `api.download` (Bearer token, `DownloadedFile` blob + Content-Disposition), saved through an object URL and a temporary link under the server's name (fallback `medicines.csv`), URL revoked; button busy while downloading; errors: 422 `CATALOG_EXPORT_TOO_LARGE` "narrow the filters", 400s as the API words them, 403 permission message, else "Couldn’t download the medicine list."; a person without the permission sees a notice. The Medicine list shows an "Export" link only with the permission; no sidebar item | real meno-api (`GET /api/v1/items/export`); needs `catalog.item.export` (OW IM). Mocks: sessionStorage `meno.mock.export` = `too-large` / `denied` |
| `/masters/schedules` | `features/catalog` `DrugClassificationScreen`: the six platform drug schedules, each with what the pharmacy recorded (Prescription required / Register required / Keep records years / source; every choice "Not confirmed yet" by default), medicines per schedule and a "no schedule yet" count; edit inline, Esc closes; a notice says nothing here blocks a sale | real meno-api (`/api/v1/drug-schedules`); needs `catalog.schedule.manage` (OW PH); Zod `scheduleRuleForm` |
| `/masters/manufacturers` | `features/catalog` `ManufacturersScreen` + `ManufacturerForm`: companies that make or sell medicines (search by name, GSTIN or contact; role and status filters; server paging), add and edit inline with GSTIN (same shape / PAN / check-character checks as the API), contact person, mobile, email, address; made inactive not deleted; each row counts its brands and medicines; "/" focuses search, Esc closes the form | real meno-api (`/api/v1/manufacturers`); needs `catalog.item.manage`; Zod `manufacturerForm` |
| `/masters/units` | `features/catalog` `UnitsScreen` + `UnitForm`: the units medicines are bought, stored and sold in (search by code or name, status filter, server paging 50); the pharmacy adds its own (nothing pre-loaded), code upper-cased 1 to 10 letters or digits, "Quantities can have decimals (up to 3)" tick for ml / g; made inactive not deleted; "/" focuses search, Esc closes the form | real meno-api (`/api/v1/units`); needs `catalog.item.manage`; Zod `unitForm` |
| `/masters/suppliers` | `features/party` `SuppliersScreen`: suppliers the pharmacy buys from (search by name, code, GSTIN or phone, 2+ letters; status filter; server paging 25); each row shows code, GSTIN, state code, phone and credit days. Each name opens its details; read-only until the Add supplier page ships; "/" focuses search, Esc clears it | real meno-api (`/api/v1/suppliers`); needs `party.supplier.view` (OW BM IM AC) |
| `/masters/suppliers/detail?id=` (PAGES.md `/masters/suppliers/[id]`) | `features/party` `SupplierDetailsScreen`: Profile (name, print name, code, GSTIN, state, phone) and Business (credit days, status, added, last updated) cards; contacts, licences, bank, tax and purchase history are a "Not built yet" block until the Add supplier page; no edit (no write API); Esc goes back; a missing id shows a friendly not-found | real meno-api (`GET /api/v1/suppliers/{id}`); needs `party.supplier.view` |
| `/masters/suppliers` | `features/party` `SuppliersScreen`: suppliers the pharmacy buys from (search by name, code, GSTIN or phone, 2+ letters; status filter; server paging 25); each row shows code, GSTIN, state code, phone and credit days. Read-only until the Add supplier page ships; "/" focuses search, Esc clears it | real meno-api (`/api/v1/suppliers`); needs `party.supplier.view` (OW BM IM AC) |
| `/masters/customers` | `features/party` `CustomersScreen`: retail customers and wholesale retailers together (search by name, code, GSTIN or phone, 2+ letters; type filter All / Customers / Retailers; status filter; server paging 25); each row shows code, GSTIN, state code, phone, credit days and a Retailer badge. Read-only until the Add customer page ships; "/" focuses search, Esc clears it | real meno-api (`/api/v1/customers`); needs `party.customer.view` (OW BM PH BO AC) |
| `/masters/customers/detail?id=` (PAGES.md `/masters/customers/[id]`) | `features/party` `CustomerDetailsScreen`: Profile (name, print name, code, GSTIN, state, type, phone) and Business (credit days, status, added, last updated) cards; address, age / gender, allergies, retailer licences, credit limit and sales history are a "Not built yet" block until the Add customer page; no edit (no write API); Esc goes back; a missing id shows a friendly not-found | real meno-api (`GET /api/v1/customers/{id}`); needs `party.customer.view` |
| `/masters/brands` | `features/catalog` `BrandsScreen` + `BrandForm`: brands (search, company and status filters, server paging) with Made by / Sold by picked from the manufacturers; add and edit inline, made inactive not deleted; each row counts the medicines whose brand text matches; "/" focuses search, Esc closes the form | real meno-api (`/api/v1/brands`); needs `catalog.item.manage`; Zod `brandForm` |
| `/masters/salts` | `features/catalog` `SaltsScreen`: salts (search, paging, add / rename / make inactive inline) and compositions (salt + strength + unit lines, picked from the salt list; the API refuses a repeat in any order; made inactive, not edited); "Show inactive"; read-only without `catalog.item.manage` | real meno-api (`/api/v1/salts`, `/api/v1/compositions`); needs `catalog.item.view`; Zod `saltForm`, `compositionForm` |
| `/masters/categories` | `features/catalog` `CategoriesScreen`: categories and therapeutic classes (two-level trees, add / rename / make inactive inline, Enter saves, Esc cancels) and storage conditions (range °C, cold chain); "Show inactive" | real meno-api (`/api/v1/item-categories`, `/api/v1/storage-conditions`); needs `catalog.item.manage`; Zod `categoryForm`, `storageConditionForm` |
| `/masters/items/discontinued` (CAT-28, PAGES.md "Discontinued items") | `features/catalog` `DiscontinuedScreen` + `DiscontinueDialog` + `ItemPicker` (pure helpers in `discontinued.ts`): discontinued medicines newest first (name and replacement link to details, code, manufacturer, date, reason; search 2+ letters, server paging 25; columns from 1024 px, stacked below). With `catalog.item.discontinue` (OW IM PH): "Mark a medicine discontinued" (medicine search, date default today and not later, reason 0/200 counter, optional replacement; Zod `discontinueForm`), Edit per row, "Put back in use" with a confirm; Ctrl/Cmd+Enter saves, Esc closes; writes send `If-Match`, a 409 shows "Someone else changed this medicine" and reloads. The Medicines list shows a Discontinued badge and Medicine details a notice. A discontinued medicine stays in use and in search; blocking purchases, orders and sales and the "returns allowed" setting are a "Not built yet" block (rules provisional until Prakalya confirms) | real meno-api (`GET /api/v1/items/discontinued`, `PUT …/{id}/discontinuation`, `POST …/{id}/resume`); needs `catalog.item.view`. Mocks: `sessionStorage meno.mock.discontinued=conflict` forces a 409 |
| `/masters/items/detail?id=` (PAGES.md `/masters/items/[id]`) | `features/catalog` `MedicineDetailsScreen`: profile, "Edit medicine" button (`catalog.item.manage`), change history; stock by branch / batches / substitutes are placeholders until inventory, purchase and substitutes exist; Esc goes back; the list's medicine name links here | real meno-api (`GET /api/v1/items/{id}`, `…/history`); needs `catalog.item.view` |
| `/masters/items/merge` (PAGES.md "Item merge", CAT-11) | `features/catalog` `ItemMergeScreen` + `MedicinePicker`: pick the medicine to keep and the duplicate to merge away (search by name, salt or code, 2+ letters, active medicines only, the other box's pick is disabled; ↓ / ↑ / Enter in the results), side-by-side comparison (`GET /items/{id}`) where manufacturer, dosage form and schedule are marked "Must match" and show Differs / Matches as words, a warning when they differ (`mergeMismatches`, mirrors the API; the API stays the authority), "Merge" opens a `ConfirmDialog` (names both medicines, "This cannot be undone."; Cancel is focused first, Esc closes, Tab to "Merge medicines" then Enter). Success shows a link to the kept medicine and "Merge another". API answers are mapped in words by `mergeProblem` (404, 409 stale version with Reload, 422 same / already merged / inactive / mismatch with a note under each differing row). Medicine details shows "Merged into <name>" and hides Edit; the list shows "Merge duplicates" with `catalog.item.merge`. Rules are the builder's, Prakalya to confirm | real meno-api (`POST /api/v1/items/merge`, `GET /api/v1/items/{id}` with `mergedIntoId` / `mergedIntoName` / `mergedAt`); needs `catalog.item.merge` (OW IM); Zod `itemMergeForm`. Mock switch: sessionStorage `meno.mock.merge=conflict` |
| `/masters/items/edit?id=` (PAGES.md `/masters/items/[id]/edit`) | `features/catalog` `EditMedicineScreen`: Details, Pharmacy, Tax, Status sections; manufacturer and dosage form are `<SuggestInput>`s (pick or type new); schedule and Rx can stay "Not set yet"; Ctrl+S saves, Esc leaves (asks when changed); version conflict offers Reload | real meno-api (`GET`/`PUT /api/v1/items/{id}` with `ifMatch`, `…/form-options`); needs `catalog.item.manage`; Zod `itemForm` |
| `/admin/imports?type=items&job=` (PLT-16, ADM-06 Import centre; PAGES.md "Medicine import") | `features/imports` `ImportCentreScreen` (+ `UploadCard`, `JobsList`, `JobDetail`, `JobRows`, `DownloadButton`): type picker, columns / limits / `allowed` all from `GET /imports/types`; template download; drop or pick a .csv / .xlsx (size checked against the type's `maxFileBytes`); jobs table (status filter, paging 20, polled while a job moves); one job is followed live (TanStack `refetchInterval` while UPLOADED / VALIDATING / COMMITTING), counts, warnings, rows in tabs All / Errors / Ready / Added, Approve (confirm: error rows are skipped; `If-Match` version, 409 offers Reload), Download error rows, Run again, Discard; read-only without `imports.job.manage` or the type's permission; Esc goes back; CSV downloads use `responseType: "text"` in `@meno/api-client` | real meno-api (`/api/v1/imports`, `…/types`, `…/types/{type}/template`, `…/{id}`, `…/rows`, `…/errors`, `…/approve`, `…/rerun`, `…/discard`); needs `imports.job.view`. "Uploaded by" is not shown: the API gives only the user's id |
| `/reports/audit` | `features/reports` `AuditScreen` (+ `AuditEntryPanel`): entries newest first, filters (period, person, kind of record, action, one record via "History of this record"), before / after table, paging 50 | real meno-api (`/api/v1/audit-events`, `…/options`); needs `audit.log.view`; read-only. Two-line rows on phones and beside an open entry |
| `/platform/login`, `/platform/reference-data` | `features/platform` (`PlatformLoginScreen`, `ReferenceDataScreen`, `DatasetCard`, `LoadFileForm`, `LoadHistory`) in `PlatformShell` (the app shell's `ShellFrame` with the NAVIGATION.md "Platform sidebar" menu, `PLATFORM_ITEMS`) | real meno-api (`/api/v1/platform/auth/login`, `/platform/reference-data`, `…/{code}/loads` multipart); MENO staff only (ADR-0020): own in-memory session (`features/platform/session.ts`) and client (`lib/platformApi.ts`, never refreshes), so a reload means signing in again. Zod `platformLogin`, `referenceLoad`. Mock staff: admin@meno.test / platform-pass-12 |
| `/onboarding/data` `devices` `plan` `practice` `license` `help` | `LaterStep` ("Coming in Pn", skip if optional) | checklist `available: false` |

- **PIN lookup** (PLT-22, ADR-0021): `features/reference` (`usePincode`, `citySuggestions`, `PinLookup`). Address forms (`CompanyStep`, `BranchesStep`) show the PIN's district and state under the address, fill District / State only when empty (State stays locked to the GSTIN; a branch keeps the company's state), warn when the PIN is in another state, and make City a `<SuggestInput>` of the PIN's post offices. Every new address form (customers, suppliers, doctors, company settings) uses the same three pieces.
- `/invite` uses `?token=` (not `/invite/[token]`) and Edit medicine uses `/masters/items/edit?id=`: a static export can't pre-render unknown tokens or ids (ADR-0003).
- Session: access token in memory only (`lib/session.ts`); `meno_refresh` HttpOnly cookie restores it on reload via `/auth/refresh` (single-flight in `@meno/api-client`). Dev proxies `/api` to `MENO_API_ORIGIN` so the cookie is same-origin.
- Updates of versioned resources pass `ifMatch: version` to `@meno/api-client` (sent as `If-Match: "3"`, API_GUIDELINES.md).
- API types are generated (`pnpm gen:api`); `packages/api-client/src/overrides.ts` corrects 4 springdoc gaps until the backend annotations are fixed (listed in that file).
- **Mocks are local-dev only**: `NEXT_PUBLIC_API_MOCKING=all|missing|off` works only under `next dev`; `next build` (staging, production) always uses the real API, the MSW code is pruned and `mockServiceWorker.js` is deleted from `out/`.

## Navigation (NAV-01)

The sidebar menu is defined in `docs/design/NAVIGATION.md` (Dashboard + 10 groups: routes, edition, feature IDs, section, `G` shortcut, permission). `pnpm gen:nav` writes `src/config/nav.generated.ts` from it, from PAGES.md (sub-pages) and from the route folders (an item is live once `app/(app)<route>/page.tsx` exists); never edit that file or add menu items in code. `src/config/nav.ts` holds the logic only (`buildMenu`, `canOpen`, `locate`, `goToKeys`).

- Shell: `app/(app)/layout.tsx` → `RequireSession` + `components/layout/AppShell` (`ShellFrame` = `Sidebar` + `TopBar`, with `UserMenu`). MENO staff pages (`app/platform/(staff)`) use the same `ShellFrame` with `PLATFORM_ITEMS` and a staff account menu. Every signed-in workspace page goes under `app/(app)/`; onboarding keeps its own frame.
- Sidebar prefs (rail / open, open groups) live in `stores/sidebar.ts` (localStorage). ≥ 1280 px the panel pushes the page; narrower it covers it; < 768 px it opens from the top bar.
- Edition filtering is ready (`CompanyEdition`) but shows both editions until `company.edition` ships (PLT-02).
- `G` go-to keys come from the Shortcut column (`hooks/useGoToShortcuts.ts`); the rest of the registry is NAV-04.

## Feature ownership

| Feature folders | Owner |
|---|---|
| `auth purchase inventory pos wholesale` + shell | Meyyarivu |
| `company branches users settings admin accounting payments platform` | Nitheesh |
| `catalog parties returns compliance` | Ashok |
| `pricing gst dashboard reports crm delivery channels` | Gokul |

Source of truth: `docs/team/OWNERSHIP_MATRIX.md`.

## Page patterns (built in `@meno/ui`, reuse everywhere)

All four are layout shells: they draw, they hold no server data and make no permission decisions (the screen does both).

| Pattern | For | Key parts |
|---|---|---|
| `ListPage` | Any master list | `PageHeader`, one toolbar row (`SearchInput` + `Segmented` / `FilterBar`), hint line, body (`DataList`, `DataTable`, `EmptyState`, error `Callout`), `Pagination` footer |
| `FormPage` | Create/edit masters | `<form>` with header, error `Callout`, your `Card` sections, sticky Save / Cancel bar; Ctrl/Cmd+Enter saves, Esc cancels; RHF + Zod from `@meno/validation`. Small edits use `Dialog` instead |
| `ReportPage` | Registers & reports | Header + export actions, `FilterBar`, `figures` (summary tiles), `DataTable` (sortable headers, `aria-sort`), `Pagination` |
| `DocumentGrid` | Purchase/sales/return entry | Keyboard line grid: Enter next field (adds a line on the last one), Shift+Enter back, ↑ ↓ line, Ctrl+Delete removes a line; you render the inputs (RHF field array) and do all maths in `@meno/billing-engine`. Movement rules are `moveInGrid` (unit-tested) |
| `PosScreen` | Retail counter | See DESIGN_LANGUAGE §9 |

Building blocks next to them: `Dialog`, `ConfirmDialog` (Cancel focused first, stays open until you close it so a failed call can show its error), `Menu` (row actions), `Tabs`, `Combobox` (pick one listed value from a long API list; `SuggestInput` is for free text), `DataTable`, `Select`, `DatePicker`, `Badge`, `EmptyState`. Toasts are `sonner` (mounted in `app/providers.tsx`).

## Rules

1. Data only via `@meno/api-client` + TanStack Query hooks in `queries.ts`. Mutations: optimistic only for harmless UI state; **never optimistic for posting documents**.
2. Every request carries `X-Branch-Id` (added in `lib/api.ts`). Posting mutations generate an `Idempotency-Key` once per user intent (store it in the form state so retries reuse it).
3. Money values stay strings from the API; any arithmetic via `@meno/billing-engine` (decimal.js). Never `Number(amount)` for maths.
4. Permissions: hide/disable UI with `usePermission('sales.invoice.create')`, but never rely on it for security.
5. Forms: RHF + Zod from `@meno/validation` (same schema names as backend DTOs).
6. Dates/times rendered client-side only; format with helpers.
7. No `useEffect` data fetching; no copying server data into `useState`.
8. Validation: every form uses a Zod schema from `@meno/validation` that mirrors the backend rules; show all field errors returned by the API (Problem Details `errors[]`) next to their fields. The UI check is for speed, the API is the authority.
9. **No hard-coded option lists or business values**: states, units, payment modes, schedules, tax rates, discount limits come from the API (cached). Gate UI with permissions, never role names.
10. Accessibility: real buttons/links, labels, focus states, `aria-*` from Radix components.

## Commands (from P1)

`cp apps/web/.env.example apps/web/.env.local` · `pnpm --filter web dev` · `pnpm --filter web test` · `pnpm --filter web e2e` · `pnpm typecheck` · `pnpm check:design`

## Mistakes to avoid

- Wrap Radix-based controls (Select, ChoiceCards, Segmented, DatePicker) in `<Field>`; they read the label/aria wiring from Field's context, a `<Controller>` in between can't receive cloned props.
- Form field names must not contain `.` (react-hook-form reads it as nesting). Map API keys like `stock.near_expiry_days` to flat names (see ConfigurationStep).
- Single-use POSTs triggered by a page load (email link) use a query keyed by the token, not a mutation in an effect (Strict Mode remounts).
