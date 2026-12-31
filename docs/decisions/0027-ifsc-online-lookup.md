# ADR-0027: IFSC codes missing from Marunthagam's list are looked up online (ifsc.razorpay.com)

- Status: Accepted
- Date: 2026-12-23
- Deciders: Nitheesh

## Context
Bank forms (the business's own accounts, suppliers' accounts) fill bank and branch from an IFSC (PLT-22, PTY-20). Until now the only source was `ref_ifsc`, loaded by Marunthagam staff from RBI's list (`/platform/reference-data`). On staging and on a fresh install the list is empty, so every IFSC was unknown and the person typed the bank and branch. Asked by Nitheesh (23-12-2026): wherever Marunthagam asks for an IFSC, fetch the details from `https://ifsc.razorpay.com/{ifsc}`.

## Options considered
1. **Browser calls ifsc.razorpay.com directly.** + No backend work. − Breaks "one backend" (AGENTS.md §4 rule 1), and the save path, which decides the stored bank and branch, would not know the answer.
2. **Online directory only, from the API.** + Always fresh. − A free service without an SLA behind every bank form; nothing offline.
3. **Marunthagam's list first, online directory for the rest**, as for PIN codes (ADR-0021). + Works on day one, a loaded list keeps working when the service is down. − A second source to keep an eye on.

## Decision
Option 3.
- Port `integrations::api.IfscDirectory`, adapter `integrations.ifsc.RazorpayIfscAdapter` (`GET /{ifsc}`, 5 s timeout, keyless). HTTP 404 = unknown IFSC; any other error, a timeout, an unreadable body or an answer about another IFSC = directory unavailable.
- Settings: `MENO_IFSC_PROVIDER` = `razorpay` (default) | `none` (list only; tests use it), `MENO_IFSC_BASE_URL`, `MENO_IFSC_TIMEOUT`.
- `platform` `ReferenceLookup.ifsc`: `ref_ifsc` first; on a miss, the directory. The answer goes through the same rules as a file row (`IfscFile.fromDirectory`: bank and branch required, lengths capped, "NA" = not known). Answers, including "unknown", are kept in memory for 24 h (at most 5,000 codes); an outage is not cached.
- The endpoint is unchanged: `GET /api/v1/reference/ifsc/{ifsc}`. Saving a bank account uses the same lookup, so the directory's bank and branch win over typed ones.
- Only a well-formed IFSC leaves Marunthagam: never the account number, the holder or the business. Answers are **not** written to `ref_ifsc`: that list stays exactly what was loaded.
- The directory being down or not knowing a code is "unknown": the form asks for the bank and branch. A lookup never blocks saving.
- Every web form with an IFSC field uses `useIfscLookup` + `<IfscLookup>` (`apps/web/src/features/reference/components/IfscLookup.tsx`).

## Consequences
+ Bank forms show bank, branch and address on staging and new installs without loading a file.
+ Swapping the provider is a new adapter.
− ifsc.razorpay.com is a free service; we found no published SLA. Its repository says the code is MIT and the dataset is public domain (R-30). Watch the `IFSC directory` warnings in the API log; switch to `none` if it misbehaves.
− Saving an account looks the IFSC up again. It is normally answered from memory; during an outage the save can wait up to the timeout before the typed bank and branch are used.
− The desktop app works offline only with a loaded list. The import workbook checks only the IFSC's shape: no lookup per row.
