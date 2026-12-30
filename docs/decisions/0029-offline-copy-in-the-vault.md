# ADR-0029: The desktop's offline copy is an encrypted vault file, not a database

- Status: Accepted; storage and refresh replaced by [ADR-0033](0033-offline-data-in-sqlite.md)
- Date: 2026-12-24
- Deciders: AI agent for Hub #309 / #244 (for review by Nitheesh)

## Context
DSK-02 and POS-15 need the counter's stock and prices on the computer, and bills waiting to be sent. OFFLINE_SYNC.md
and ADR-0004 planned SQLite encrypted with SQLCipher. That needs a native module (`better-sqlite3` with SQLCipher)
built for every Electron version and platform. The desktop app already has an encrypted store (`devices/vault.ts`, one
file per name, encrypted by the OS keystore) and a signed outbox.

## Decision
- The offline copy is **one read-only JSON document** for the counter's branch (`GET /api/v1/pos/offline-catalogue`),
  kept by the vault and replaced whole at each refresh. No delta pull, no local writes, so no database is needed.
  Waiting bills stay in the signed outbox; the stock they took is subtracted when the copy is read.
- No native dependency is added. The copy holds no customer, patient or cost data.
- A restart without a connection stays signed in **as the person who was signed in**: who they are and their
  permissions are kept in the vault, and dropped on sign-out, idle sign-out, while the counter is locked (PLT-10), a refusal from the server or when the copy is
  older than `meno.sync.offline-catalogue-max-age-hours` (72). There is no offline password or PIN sign-in.

## Consequences
+ Nothing to compile or migrate on the counter PC; retiring a computer wipes the copy with the vault.
- The whole copy is read into memory and rewritten at each refresh. It is capped at
  `meno.sync.offline-catalogue-max-batches` (20,000) batches; a branch beyond that needs a real database and a delta
  pull, which would replace this decision.
- Protection is that of the OS keystore (as for the outbox), not a separate database key.
