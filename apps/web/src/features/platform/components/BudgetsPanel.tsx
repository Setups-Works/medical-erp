"use client";

import type { Reliability, ReliabilityBudget } from "@marunthagam/api-client";
import { Badge, Callout, DataList, formatDate, type DataColumn } from "@marunthagam/ui";

/** The budgets CI holds every change to, and the newest measurement of each. A broken budget fails the build, so what is shown here is what shipped. */
export function BudgetsPanel({ data }: { data: Reliability }) {
  const limit = (b: ReliabilityBudget) => `${b.percentile ? `p${b.percentile} ` : ""}≤ ${b.thresholdMs} ms`;
  const state = (b: ReliabilityBudget) => (!b.latest ? <Badge tint="slate">Not measured</Badge> : b.passed ? <Badge tint="green">Met{b.stale ? " (old)" : ""}</Badge> : <Badge tint="red">Broken</Badge>);
  const value = (b: ReliabilityBudget) => (b.latest ? `${b.latest.valueMs} ms · ${formatDate((b.latest.measuredAt ?? "").slice(0, 10))}${b.latest.buildRef ? ` · ${b.latest.buildRef}` : ""}` : "");
  const columns: DataColumn<ReliabilityBudget>[] = [
    { id: "what", header: "Budget", track: "minmax(0,1.6fr)", cell: (b) => <><span className="block font-medium text-ink">{b.label}</span><span className="block text-[12.5px] text-ink-3">{b.measuredOn}</span></> },
    { id: "limit", header: "Limit", track: "130px", cell: limit },
    { id: "latest", header: "Latest", track: "minmax(0,1.4fr)", cell: value },
    { id: "state", header: "", track: "130px", cell: state },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="rel-budgets">
      <Callout tone="info">The item search and bill save budgets are measured by a test on the API; the keystroke and page-load budgets by a browser test. Both read <code>contracts/performance/budgets.json</code> and fail the build when a budget is broken.</Callout>
      <DataList items={data.budgets ?? []} getKey={(b) => b.code ?? ""} columns={columns} stacked={(b) => (<><span className="flex items-center gap-2 font-medium">{b.label}{state(b)}</span><span className="text-[12.5px] text-ink-3">{limit(b)} · {value(b) || "not measured"}</span></>)} emptyTitle="No budgets." data-testid="rel-budget-list" />
    </div>
  );
}
