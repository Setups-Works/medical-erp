"use client";

import { Button, Callout, Card, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useAuditIntegrity, useVerifyAudit } from "@/features/reports/queries";
import { formatDateTime } from "@/features/reports/utils";

/**
 * "Verify records" (SEC-01): the log is a chain, so a change, a removal or an insertion made behind the application's
 * back is found and named. Shows what the nightly check said and lets the auditor run it again now.
 */
export function AuditIntegrityPanel() {
  const status = useAuditIntegrity();
  const verify = useVerifyAudit();
  const result = verify.data;

  if (status.isError) return <Callout tone="critical">{problemMessage(status.error, "Couldn't load the record check.")}</Callout>;
  if (status.isPending) return <Skeleton className="h-28 w-full" />;
  const s = status.data;
  const last = s.lastCheck;

  return (
    <div className="flex max-w-3xl flex-col gap-4" data-testid="audit-integrity">
      <Card className="flex flex-col gap-3 p-4">
        <p className="text-[13.5px] text-ink-2">
          Every entry is linked to the one before it, so nobody can change, remove or slip in an entry without it showing. Each night the chain is checked
          {s.signingConfigured ? " and its newest entry is signed (an anchor)." : "; signed anchors start once the server's signing key is set."}
        </p>
        <dl className="grid grid-cols-2 gap-3 text-[13px] sm:grid-cols-4">
          <Figure label="Entries in the chain" value={String(s.chainedEntries ?? 0)} />
          <Figure label="Latest number" value={s.lastSeq == null ? "None yet" : String(s.lastSeq)} />
          <Figure label="Signed anchors" value={String(s.anchors ?? 0)} />
          <Figure label="Last nightly check" value={last?.checkedAt ? formatDateTime(last.checkedAt) : "Not yet"} />
        </dl>
        {last && !last.ok && <Callout tone="critical">The last nightly check found a problem: {last.reason}</Callout>}
        {last?.ok && <Callout tone="success">The last nightly check found nothing wrong ({last.rowsChecked} entries).</Callout>}
      </Card>

      <div className="flex flex-wrap items-center gap-3">
        <Button onClick={() => verify.mutate()} loading={verify.isPending} data-testid="audit-verify">
          Verify records now
        </Button>
        {verify.isError && <span className="text-[13px] text-critical">{problemMessage(verify.error, "Couldn't check the records.")}</span>}
      </div>

      {result && (
        <div data-testid="audit-verify-result">
          {result.ok ? (
            <Callout tone="success">
              All {result.rowsChecked} entries are intact{(result.anchorsChecked ?? 0) > 0 ? `, and they match ${result.anchorsChecked} signed anchor${result.anchorsChecked === 1 ? "" : "s"}` : ""}.
            </Callout>
          ) : (
            <Callout tone="critical">
              {result.reason} Keep the database as it is and tell your Marunthagam administrator: this is a serious finding.
            </Callout>
          )}
        </div>
      )}
    </div>
  );
}

function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex flex-col gap-0.5">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className="text-[14px] font-medium text-ink">{value}</dd>
    </div>
  );
}
