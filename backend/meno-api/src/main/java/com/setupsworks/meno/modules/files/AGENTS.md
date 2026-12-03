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
- No `signedUrl` yet: it comes with object storage. Nothing downloads a stored file through the API today.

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

## Events published
—

## Allowed dependencies
`audit::api` (records the upload).

## Error codes
FILES_TOO_LARGE (400), FILES_TYPE_NOT_ALLOWED (400)

## Module rules
1. Private storage; signed URLs ≤ 5 min (when object storage arrives).
2. Validate the type by content sniffing; size limits per purpose come from the caller's configuration (no limit is written in code or SQL).
3. Tenant on every row (RLS); the object key / path prefix = tenant id once object storage is used.
4. Not built: virus scan (P5, SEC-17), download endpoint, retention / clean-up of files whose job was discarded, other kinds (PDF, images).

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
