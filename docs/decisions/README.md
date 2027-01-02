# Architecture Decision Records

An ADR records one significant decision: context, decision, consequences. Write one when you change module boundaries, add a framework/infrastructure piece, change data/money/sync rules, or reverse an earlier ADR. Copy [0000-template.md](0000-template.md). Status: Proposed → Accepted (by Nitheesh) → Superseded by ADR-x.

| # | Decision | Status |
|---|---|---|
| [0001](0001-monorepo.md) | Monorepo: pnpm + Turborepo for TS, Maven for backend | Accepted |
| [0002](0002-modular-monolith.md) | Modular monolith with Spring Modulith | Accepted |
| [0003](0003-nextjs-static-spa.md) | Next.js as static SPA; Spring Boot is the only backend | Accepted |
| [0004](0004-electron-desktop-offline.md) | Electron desktop with SQLite offline billing | Accepted |
| [0005](0005-azure-vm-docker-compose.md) | Azure VM + Docker Compose + managed PostgreSQL | Accepted (hosting until the pilot: ADR-0018) |
| [0006](0006-shared-schema-multitenancy.md) | Shared-schema multi-tenancy with RLS | Accepted |
| [0007](0007-inventory-ledger-immutable-docs.md) | Inventory movement ledger and immutable posted documents | Accepted |
| [0008](0008-mobile-deferred.md) | Mobile app deferred to P7 | Accepted |
| [0009](0009-problem-details-no-envelope.md) | Plain resources + RFC 9457 errors instead of response envelope | Accepted |
| [0010](0010-uuidv7-keys.md) | UUIDv7 primary keys | Accepted |
| [0011](0011-shared-calculation-vectors.md) | Calculation parity through shared test vectors | Accepted |
| [0012](0012-design-language.md) | Paper-and-ink design language on shadcn/ui | Accepted |
| [0013](0013-postgresql-system-of-record.md) | PostgreSQL is the only product database | Accepted |
| [0014](0014-configuration-over-hardcoding.md) | Configuration over hard-coding, four-layer validation | Accepted |
| [0015](0015-license-keys-signed-certificates.md) | License keys + server-side licenses + Ed25519-signed certificates | Proposed |
| [0016](0016-tamper-evident-records-and-device-signing.md) | Hash-chained posted records and device-signed offline bills | Proposed |
| [0017](0017-ai-assistant-shared-llm.md) | AI assistant on one shared LLM provider, behind marunthagam-api tools | Proposed |
| [0018](0018-azure-app-service.md) | Azure App Service (Java 21, shared B1 plan) for marunthagam-api until the pilot | Accepted |
| [0019](0019-per-tenant-roles-overlay.md) | Per-tenant roles as an overlay on Marunthagam's default roles | Proposed |
| [0020](0020-platform-staff-realm.md) | A separate realm for Marunthagam platform staff | Proposed |
| [0021](0021-pincode-online-lookup.md) | PIN codes missing from Marunthagam's list are looked up online (api.postalpincode.in) | Accepted |
| [0024](0024-field-sales-on-the-web.md) | Salesman field orders as a web page with an offline day in the browser | Proposed |
| [0025](0025-screen-languages.md) | Screens translated where elements are created, with the English text as the key | Proposed |
| [0026](0026-public-api-keys.md) | Other programs use the ordinary API with a scoped key | Proposed |
| [0027](0027-ifsc-online-lookup.md) | IFSC codes missing from Marunthagam's list are looked up online (ifsc.razorpay.com) | Accepted |
| [0028](0028-field-collection-and-camera-count-on-the-web.md) | Field collection and camera stock counting are web pages (MOB-03, MOB-05) | Proposed |
| [0029](0029-offline-copy-in-the-vault.md) | The desktop's offline copy is an encrypted vault file, not a database | Accepted |
| [0030](0030-owner-overview-on-the-web.md) | The owner app is a web page; phone alerts need it open (MOB-01) | Proposed |
| [0031](0031-quick-billing-on-the-phone-web.md) | Small-shop quick billing is a phone web page with Web Bluetooth printing (MOB-06) | Proposed |
| [0032](0032-whatsapp-linked-device.md) | A business may send WhatsApp through its own linked phone (unofficial), beside the Cloud API | Accepted |
| [0033](0033-offline-data-in-sqlite.md) | The desktop's offline data is in the SQLite that comes with Electron, refreshed in parts | Accepted |
| [0034](0034-offline-numbers-credit-returns.md) | Offline numbers, credit, returns and held bills | Accepted |
| [0035](0035-desktop-opens-from-this-computer.md) | The desktop app opens from this computer first, and has no local web server | Proposed |
| [0036](0036-one-mobile-app-for-every-role.md) | One mobile app for every role; permissions decide the screens | Accepted |
