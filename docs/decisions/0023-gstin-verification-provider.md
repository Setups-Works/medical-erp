# ADR-0023: GSTIN verification provider (PTY-15, INT-17)

- Status: Accepted (Nitheesh, 2026-12-18). The vendor is still open: it is chosen with the e-invoice GSP in #380.
- Date: 2026-12-13
- Deciders: Nitheesh (Jeeva's comparison)

## Context
The Fetch button needs a provider that returns legal name, trade name, address, state, registration type and an Active / Cancelled / Suspended status. The endpoint and a `gstverify` adapter exist, with the provider switch `MENO_GSTIN_PROVIDER` defaulting to `none`. The desk comparison ([GSTIN_VERIFICATION_PROVIDERS.md](../product/research/GSTIN_VERIFICATION_PROVIDERS.md)) found per-call prices under Rs 1 across vendors, so price does not decide this. The `gstverify` service is an unofficial third party with unknown terms, limits and uptime. No vendor's returned fields were confirmed, including a distinct cancelled status.

## Options considered
1. **The e-invoice GSP's GSTIN search** (one contract and one sandbox with INT-01, as R-31 prefers).
2. **A dedicated verification vendor** with annual call packs.
3. **The unofficial `gstverify` service** (what the adapter uses today).
4. **Scrapers.** Rejected: they can return format-derived data that is not live.

## Decision (proposed)
- **Production uses option 1**, decided together with the GSP choice (#380). Until then the switch stays `none` and the user types details by hand (saving never depends on the provider).
- `gstverify` stays a development and demo adapter only; it is not enabled in production.
- Before accepting any vendor, Jeeva calls its sandbox with synthetic GSTINs and one known cancelled GSTIN and records the fields, rate limit, timeout and whether data is live or cached.
- Provider terms are checked for data retention (DPDP, R-23) because a sole proprietor's GSTIN can be personal data.

## Consequences
- R-31 and `GSTIN_FETCH.md` are updated when this is accepted.
- If the GSP does not return a clear cancelled or suspended status, option 2 is used for this one call.
