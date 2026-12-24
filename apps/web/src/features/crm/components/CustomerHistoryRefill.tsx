"use client";

import type { CustomerHistoryRefill as Refill, CustomerHistoryRefillItem } from "@marunthagam/api-client";
import { DataTable, formatDate, type TableColumn } from "@marunthagam/ui";
import { REFILL_DISCLAIMER, typicalGapText } from "../utils";

/**
 * Refill pattern tab: medicines bought on several different days in the window, how often and when the next purchase would
 * fall if the same gap repeated. Descriptive only: no reminders, no messages, no forecast. The window, minimum and list size
 * are the API's settings and are shown from its answer.
 */
export function CustomerHistoryRefill({ refill }: { refill: Refill | undefined }) {
  const columns: TableColumn<CustomerHistoryRefillItem>[] = [
    { key: "name", header: "Medicine", cell: (r) => r.itemName },
    { key: "n", header: "Purchases", numeric: true, cell: (r) => String(r.purchases) },
    { key: "last", header: "Last bought", numeric: true, cell: (r) => formatDate(r.lastPurchaseDate) },
    { key: "gap", header: "Typical gap", cell: (r) => typicalGapText(r.typicalGapDays) },
    { key: "next", header: "Day after one more gap", numeric: true, cell: (r) => formatDate(r.expectedNext) },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="history-refill">
      <p className="text-[13px] text-ink-2">
        {refill
          ? `Medicines bought on ${refill.minPurchases} or more different days between ${formatDate(refill.windowFrom)} and ${formatDate(refill.windowTo)} (the last ${refill.windowMonths} months), most often first. Up to ${refill.top} are listed.`
          : "Medicines bought on several different days."}
      </p>
      <DataTable label="Refill pattern" rows={refill?.items ?? []} getKey={(r) => r.itemId ?? r.itemName ?? ""} columns={columns} loading={!refill} emptyTitle="No medicine was bought on enough different days to show a pattern." data-testid="history-refill-table" />
      <p className="text-[12px] text-ink-3" data-testid="history-refill-note">
        {REFILL_DISCLAIMER} Typical gap is the middle value of the gaps between purchase days; bills of the same day count once; cash and credit bills are not told apart.
      </p>
    </div>
  );
}
