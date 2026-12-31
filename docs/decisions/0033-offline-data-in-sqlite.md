# ADR-0033: The desktop's offline data is in the SQLite that comes with Electron, refreshed in parts

- Status: Accepted
- Date: 2026-12-30
- Deciders: AI agent, asked for by Nitheesh (for review). Replaces the storage and refresh parts of ADR-0029; its rules on staying signed in still hold.

## Context
ADR-0029 kept the offline copy as one encrypted file, downloaded and written whole every five minutes and after every
bill, and said that a larger branch needs a database and a delta pull. The waiting bills were one file too, rewritten at
each bill. SQLCipher (ADR-0004) needs a native module built for each Electron version and platform. Electron now has
SQLite built in (`node:sqlite`; checked in Electron 38: Node 22.19, SQLite 3.50).

## Decision
- `offline.db` in the vault folder holds the copy in **parts** and each waiting bill as **one row**. No new dependency.
- Every value is encrypted with AES-256-GCM and tied to its row. The key is random and kept by the OS keystore through
  the vault. Row numbers, bill ids and hashes are readable; nothing about a medicine, price or bill is.
- Writes are transactions, `synchronous = full`: a bill the counter calls saved is on the disk.
- **Refresh:** `POST /api/v1/pos/offline-catalogue/changes`. The computer sends the hash of each part it holds and gets
  the settings and only the parts that differ. The server remembers nothing per computer, so a lost or repeated answer
  can't put them out of step. The desktop app accepts a change only if every part then has the expected hash; otherwise
  the whole copy is taken again.
- An older server or an older desktop app uses the whole-copy endpoint as before. Older vault files are taken over once.
- A damaged file is put aside, never deleted, and the person is told: it may hold bills. A key that can't be read is
  never replaced.

## Consequences
+ After a bill only the parts with its medicines travel and are written.
+ Nothing native to compile.
- `node:sqlite` is marked experimental by Node: check it at each Electron upgrade (`tests/localDb.test.ts`, `smoke`).
- The server still reads the whole branch to work out the hashes, and the page still holds the copy in memory while open.
  The limit of 20,000 batches stays.
- The waiting bills are kept twice, also in the file older versions read (31-12-2026): going back to an older desktop app
  finds them, and so does this one when the database was damaged. A bill sent by both gets the same answer.
