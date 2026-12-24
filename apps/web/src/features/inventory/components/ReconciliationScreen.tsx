"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { DriftLine, ReconciliationRun } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataList, Pagination, ReportPage, Segmented, formatCount, type DataColumn } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { DRIFT_PAGE_SIZE, useReconciliation, useReconciliationRuns, useRunReconciliation, type DriftView } from "../queries";
import { DRIFT_VIEW_OPTIONS, RECONCILIATION_NOTES, RECONCILIATION_RUN, RECONCILIATION_VIEW, driftHeadline, driftWords, formatQty, hasDrift, runStatus, runTrigger, signedQty } from "../utils";

/**
 * Stock reconciliation (/inventory/reconciliation, INV-12): does each batch's stock balance match the ledger of its
 * movements? A status line says "No drift" or "N batches differ", the table lists the batches whose balance and ledger
 * disagree (signed difference, worded) or every batch checked, and Recent checks lists the runs. With
 * inventory.reconciliation.run "Run check now" records a new run (it changes no stock and fixes nothing). Counting the shelf
 * against the system needs stock count, which is not built; the page says so. "Run check now" is a button: Tab, Enter.
 */
export function ReconciliationScreen() {
  const permissions = usePermissions();
  const [view, setView] = useState<DriftView>("DRIFT");
  const [page, setPage] = useState(0);
  const recon = useReconciliation(view, page);
  const runs = useReconciliationRuns();
  const run = useRunReconciliation();
  const [runError, setRunError] = useState<string | null>(null);
  const canRun = permissions.has(RECONCILIATION_RUN);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(RECONCILIATION_VIEW);

  const runNow = async () => {
    setRunError(null);
    try {
      const result = await run.mutateAsync();
      toast.success(result.status === "CLEAN" ? "Check finished: no drift." : `Check finished: ${driftHeadline(result.driftCount)}`);
    } catch (e) {
      setRunError(problemMessage(e, "Couldn't run the check. Try again."));
    }
  };

  const header = {
    eyebrow: "Inventory",
    title: "Stock reconciliation",
    description: "Whether each batch’s stock balance matches its ledger of movements.",
    actions: !denied && canRun ? (
      <Button onClick={() => void runNow()} loading={run.isPending} data-testid="run-check">
        Run check now
      </Button>
    ) : undefined,
  };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock reconciliation. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const summary = recon.data?.summary;
  const figures = summary
    ? [
        { label: "Batches checked", value: formatCount(summary.batchesChecked) },
        { label: "Batches that differ", value: formatCount(summary.driftCount) },
        { label: "Last check", value: summary.lastRunAt ? formatDateTime(summary.lastRunAt) : "Never", hint: summary.lastRunStatus ? runStatus(summary.lastRunStatus).label : "No check has been recorded yet" },
      ]
    : undefined;

  const list = recon.data?.items ?? [];
  const body = recon.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void recon.refetch()} data-testid="recon-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(recon.error, "Couldn't load the reconciliation.")}
    </Callout>
  ) : (
    <div className="flex flex-col gap-3">
      {summary && (
        <div data-testid="recon-status">
          <Callout tone={(summary.driftCount ?? 0) === 0 ? "success" : "warning"}>{driftHeadline(summary.driftCount)}</Callout>
        </div>
      )}
      {runError && (
        <div data-testid="run-error">
          <Callout tone="critical">{runError}</Callout>
        </div>
      )}
      <Segmented aria-label="Show" value={view} onValueChange={(v) => { setView(v as DriftView); setPage(0); }} options={DRIFT_VIEW_OPTIONS} className="self-start" />
      <DataList
        items={list}
        getKey={(l) => l.batchId ?? ""}
        columns={COLUMNS}
        stacked={stacked}
        loading={recon.isPending}
        emptyTitle={view === "DRIFT" ? "No batch differs from its ledger." : "No batches to check yet. Batches appear here once stock is received."}
        data-testid="drift-list"
      />
    </div>
  );

  return (
    <ReportPage
      {...header}
      figures={figures}
      footer={
        <div className="flex flex-col gap-4">
          <Pagination page={page} size={DRIFT_PAGE_SIZE} totalItems={recon.data?.totalItems ?? 0} totalPages={recon.data?.totalPages ?? 0} onPageChange={setPage} busy={recon.isFetching} noun="batches" />
          <RecentChecks runs={runs.data?.items} loading={runs.isPending} error={runs.isError ? problemMessage(runs.error, "Couldn't load the recent checks.") : undefined} onRetry={() => void runs.refetch()} />
          <div className="flex flex-col gap-1 text-[12.5px] text-ink-3" data-testid="recon-notes">
            {RECONCILIATION_NOTES.map((n) => (
              <p key={n}>{n}</p>
            ))}
          </div>
        </div>
      }
    >
      <div data-testid="reconciliation">{body}</div>
    </ReportPage>
  );
}

function RecentChecks({ runs, loading, error, onRetry }: { runs: readonly ReconciliationRun[] | undefined; loading: boolean; error?: string; onRetry: () => void }) {
  return (
    <Card className="flex flex-col gap-3" data-testid="recent-checks">
      <h2 className="text-[13px] font-medium text-ink-2">Recent checks</h2>
      {error ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={onRetry}>Try again</Button>}>
          {error}
        </Callout>
      ) : loading ? (
        <p className="text-[13px] text-ink-3">Loading…</p>
      ) : !runs || runs.length === 0 ? (
        <p className="text-[13px] text-ink-3" data-testid="no-checks">No check has been recorded yet. The nightly check will add one, or run one now.</p>
      ) : (
        <ul className="divide-y divide-line">
          {runs.map((r) => {
            const s = runStatus(r.status);
            return (
              <li key={r.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2 text-[13px]" data-testid="run-row">
                <Badge tint={s.tint}>{s.label}</Badge>
                <span className="text-ink">{runTrigger(r.trigger, r.requestedByName)}</span>
                <span className="text-ink-3">{formatDateTime(r.startedAt)}</span>
                <span className="tabular-nums text-ink-3">
                  {formatCount(r.driftCount)} of {formatCount(r.batchesChecked)} batches differ
                </span>
              </li>
            );
          })}
        </ul>
      )}
    </Card>
  );
}

function DiffCell({ line }: { line: DriftLine }) {
  const drift = hasDrift(line.difference);
  return (
    <span className="flex flex-col items-end">
      <span className={`tabular-nums font-medium ${drift ? "text-ink" : "text-ink-3"}`}>{drift ? signedQty(line.difference) : "0"}</span>
      <span className="text-[12px] text-ink-3">{driftWords(line.difference)}</span>
    </span>
  );
}

const COLUMNS: DataColumn<DriftLine>[] = [
  {
    id: "item",
    header: "Medicine and batch",
    track: "minmax(0,2fr)",
    cell: (l) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{l.itemName}</span>
        <span className="block text-[12px] text-ink-3">
          <span className="font-mono">{l.itemCode}</span> · Batch {l.batchNo}
        </span>
      </>
    ),
  },
  { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (l) => l.branchName },
  { id: "balance", header: "Stock balance", track: "110px", className: "text-right tabular-nums", cell: (l) => formatQty(l.balanceQty) || "0" },
  { id: "ledger", header: "Ledger", track: "100px", className: "text-right tabular-nums", cell: (l) => formatQty(l.ledgerQty) || "0" },
  { id: "diff", header: "Difference", track: "minmax(0,1.4fr)", className: "text-right", cell: (l) => <DiffCell line={l} /> },
];

function stacked(l: DriftLine) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{l.itemName}</span>
        <span className="shrink-0 text-[13px] tabular-nums text-ink">{hasDrift(l.difference) ? signedQty(l.difference) : "0"}</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="font-mono">{l.itemCode}</span>
        <span>Batch {l.batchNo}</span>
        <span>{l.branchName}</span>
      </span>
      <span className="text-[12.5px] tabular-nums text-ink-2">
        Balance {formatQty(l.balanceQty) || "0"}, ledger {formatQty(l.ledgerQty) || "0"}. {driftWords(l.difference)}.
      </span>
    </>
  );
}
