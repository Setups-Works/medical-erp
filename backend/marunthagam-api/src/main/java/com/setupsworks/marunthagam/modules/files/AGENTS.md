# Module `files` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P2 (first user: the Import centre, PLT-16) · **Features:** PLT-16

## Purpose
Keeps the files a tenant uploads (import files today; prescriptions and invoice PDFs later). Checks, from the bytes, that a file is what the caller
allows and not too large, then stores it for the signed-in tenant.

## Owns tables
`stored_file` (V202612021300: tenant RLS, audit columns, version; CHECKs keep `size_bytes = octet_length(content)` and the hash a hash).

## Public API (`files.api`)
- `FileStore.put(purpose, originalName, bytes, allowedKinds, maxBytes)` → `StoredFileInfo` (id, purpose, name, `FileKind`, size, sha256); `FileStore.get(id)` →
  `Optional<StoredFileContent>` (empty for another tenant's id, RLS + tenant filter).
- `FileKind` CSV | XLSX (the kinds the sniffer can recognise; add a value and its check in `FileSniffer` for a new kind such as PDF).
- `FileLinks.downloadLink(id, ttl)` → `Optional<URI>`: a signed GET link (≤ `FileLinks.MAX_TTL`, 5 minutes) when the bytes are in object storage, empty when they are in the database (read them with `FileStore.get`) or the file is not this tenant's. The caller checks its own permission first. Issuing a link is audited (FILE, EXPORT).

## Built so far (Hub BE #1080, 02-12-2026)
- Bytes live in `stored_file.content` (bytea) for files up to `meno.files.max-inline-bytes` (default 5 MB). ⚠ Builder's choice, Nitheesh to confirm. The
  interface hides this, so MinIO / Azure Blob can replace the column without changing a caller; the migration says so.
- **Content sniffing, never the name or the browser's MIME type** (`domain/FileSniffer`): CSV = valid UTF-8 (a byte order mark is fine) with no control
  characters other than tab / line feed / carriage return; XLSX = a zip with `xl/workbook.xml`, read through (inflated, not kept) with at most 1,000
  entries and `meno.files.max-inflated-bytes` (50 MB) in total, so a small zip bomb is refused. An `.exe` renamed `.csv`, a `.zip` renamed `.xlsx` and a
  broken archive are FILES_TYPE_NOT_ALLOWED.
- The caller's limit and the store's ceiling both apply (`min`); the size is checked before the content (FILES_TOO_LARGE).
- The original name is only shown back to the person: path parts and control characters are removed, at most 255 characters, never used as a path.
- Storing is audited (entity FILE, CREATE: purpose, size, type; never content).

## Object storage (Hub #10, 12-12-2026)
- `V202612122100`: `stored_file.storage_key`, `content` nullable, exactly one of the two (CHECK), key must start with the row's tenant id.
- `S3ObjectStorage` (AWS SDK v2 `s3` + `url-connection-client`, no Apache / Netty clients) is created only when `meno.files.s3.bucket` is set; credentials from `MENO_FILES_S3_*`, never git. Works with any S3-compatible store (Cloudflare R2 and Backblaze B2 have free tiers). With no bucket, nothing changes: bytes stay in the table. Files already in the table stay there.
- New files go to the bucket when it is on, ceiling `meno.files.s3.max-object-bytes` (25 MB, builder's choice, Nitheesh to confirm) instead of `max-inline-bytes`. The object is written before its row, so a failed insert can leave an unreferenced object (clean-up not built); a row whose object has gone missing reads as "no file".
- Test: `FilesObjectStorageIntegrationTest` against `adobe/s3mock` (round trip, signed link downloads the bytes, TTL limits, audit, other tenant sees nothing, row constraints).
- Needs a PRIVATE bucket. Not built: Azure Blob adapter (use an S3-compatible store), moving old rows to the bucket, deleting objects.

## Events published
—

## Allowed dependencies
`audit::api` (records the upload).

## Error codes
FILES_TOO_LARGE (400), FILES_TYPE_NOT_ALLOWED (400)

## Module rules
1. Private storage; signed URLs ≤ 5 min (`FileLinks`).
2. Validate the type by content sniffing; size limits per purpose come from the caller's configuration (no limit is written in code or SQL).
3. Tenant on every row (RLS); the object key / path prefix = tenant id once object storage is used.
4. Not built: virus scan (P5, SEC-17), a download endpoint for database-stored files, retention / clean-up of files whose job was discarded, other kinds (PDF, images).

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Used by medicine photos (CAT-13, 18-12-2026)
`catalog` stores photos with `purpose` ITEM_IMAGE and the kinds JPEG / PNG (the sniffer already told these apart); it keeps its own `item_image` rows pointing at `stored_file`.

## Attachments (PLT-24, V202612182600)
- `files.api.Attachments` (add / list / open / remove) links a stored file to any owner by `owner_type` + `owner_id` (`document_attachment`). The owning module checks that the owner exists and who may see or change it (first user: `purchase.PurchaseAttachmentService`, owner `PURCHASE_INVOICE`). Attaching and removing are audited.
- Virus scan: `VirusScanner` speaks clamd INSTREAM. It runs only when `meno.files.clamav.host` is set (default off); a FOUND answer is `FILES_INFECTED` (422), and a scanner that cannot be reached is `FILES_SCAN_UNAVAILABLE` (503), so nothing unchecked is stored while a scanner is configured. Without a host there is no scan: say so when you describe the feature.
- Retention (R-09, V202612182900): `retain_until` is set by the owner module from `attachments.retention_years`; `remove` refuses before that day or under `attachments.legal_hold` (`FILES_RETENTION_ACTIVE`). Nothing is deleted by age.
- Not built: object clean-up, other owners' screens (prescriptions keep their own vault).
