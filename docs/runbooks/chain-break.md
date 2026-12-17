# Runbook: record chain break (ADR-0016)

Severity S1 until proven otherwise. Owner: Nitheesh + Jeeva.

1. Freeze: put the affected tenant + branch series read-only for posting (counter keeps billing offline; sync queues).
2. Identify the first broken link: verifier output gives series, record number and expected vs actual hash.
3. Compare the row with the audit log, the daily anchor and the latest immutable backup to find what changed, when and by which DB role.
4. Restore the correct row from backup or reconstruct from the audit log; re-run the verifier until the chain is whole.
5. Rotate DB credentials if a person or process changed data outside the application; follow security-incident.md.
6. Tell the tenant what happened and give them the verification report.

## Audit log chain (SEC-01, built)
- Detection: the nightly `AuditAnchorJob` logs `AUDIT_CHAIN_BREAK tenant=<id> entry=<number> reason=<text>` at ERROR and stores the answer
  (`audit_chain_check`); the owner sees it on Audit logs → Verify records, which can also be run on demand.
- Reasons: "doesn't follow the one before it" (an entry was removed or added), "isn't linked" (the previous hash differs),
  "was changed after it was written", "no longer match the signed anchor" (entries up to an anchor's number changed or were
  removed, even if the head table was rewritten to match), "wrong signature" (the anchor itself was edited).
- Compare the entry number with the last good anchor in `audit_anchor` and with the backup of that day; the audit
  trigger and `audit_log_insert_only` only stop the application's own role, so look for who used the owner role.
- The alert rule on the log marker and the copy of anchors in immutable storage are infrastructure tasks (not set up yet).
