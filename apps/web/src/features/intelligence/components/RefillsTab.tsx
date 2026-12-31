"use client";

import Link from "next/link";
import type { IntelligenceRefill } from "@marunthagam/api-client";
import { Badge, Callout, DataTable, Pagination, formatDate, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { INTELLIGENCE_PAGE_SIZE, useExpectedRefills } from "../queries";
import { useListState } from "../useListState";
import { REFILL_STATE, flagOptions } from "../utils";
import { ListControls } from "./ListControls";

const COLUMNS: TableColumn<IntelligenceRefill>[] = [
  { key: "customer", header: "Customer", className: "py-2 min-w-[130px]", cell: (r) => <span className="flex flex-col"><Link href={`/crm/customers/detail/?id=${encodeURIComponent(r.customerId ?? "")}`} className="font-medium text-ink underline-offset-2 hover:underline">{r.customerName}</Link>{r.phone && <span className="text-[12px] text-ink-3">{r.phone}</span>}</span> },
  { key: "medicine", header: "Medicine", cell: (r) => r.itemName },
  { key: "state", header: "Status", cell: (r) => <Badge tint={REFILL_STATE[r.state ?? ""]?.tint ?? "slate"}>{REFILL_STATE[r.state ?? ""]?.label ?? r.state}</Badge> },
  { key: "expected", header: "Expected", className: "whitespace-nowrap", cell: (r) => formatDate(r.expected ?? "") },
  { key: "last", header: "Last bought", className: "whitespace-nowrap", cell: (r) => formatDate(r.lastPurchase ?? "") },
  { key: "gap", header: "Usual gap", numeric: true, cell: (r) => `${r.usualGapDays} days` },
  { key: "n", header: "Times bought", numeric: true, cell: (r) => r.purchases },
];

/** ANX-04: when a customer is expected to need a medicine again. A list to call from; nothing is sent from here. */
export function RefillsTab() {
  const s = useListState();
  const list = useExpectedRefills({ branchId: s.branchId, state: s.chosen, q: s.q }, s.page);
  const d = list.data;
  return (
    <div className="flex flex-col gap-3">
      <ListControls search={s.search} onSearch={s.setSearch} placeholder="Search customer or medicine" branch={s.branch} onBranch={s.setBranch} branches={d?.branches} flag={s.flag} onFlag={s.setFlag} flagLabel="Refill status" options={flagOptions(REFILL_STATE, d?.counts)} />
      {d && (
        <p className="text-[12.5px] text-ink-3" data-testid="intel-rules">
          Expected is the last purchase plus the usual gap between purchases. Due now: expected within {d.soonDays} days. Late: over the usual gap by more than {d.rules?.refillGracePct}%. Stopped: past {d.rules?.churnGapPct}% of the gap. The doctor may have changed the medicine, so ask before you suggest a refill.
        </p>
      )}
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the refills.")}</Callout> : (
        <DataTable label="Expected refills" rows={d?.items ?? []} getKey={(r) => `${r.customerId}-${r.itemId}`} columns={COLUMNS} loading={list.isPending} emptyTitle="No regular purchases found." data-testid="intel-refills" />
      )}
      <Pagination page={s.page} size={INTELLIGENCE_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={s.setPage} busy={list.isFetching} noun="refills" />
    </div>
  );
}
