"use client";

import { useState } from "react";
import type { RiderPerformance } from "@marunthagam/api-client";
import { Callout, DataTable, DatePicker, Field, formatCount, formatMoney, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { successText } from "../fleet";
import { useRiderPerformance } from "../queries";

const COLUMNS: TableColumn<RiderPerformance>[] = [
  { key: "name", header: "Rider", className: "min-w-[130px]", cell: (r) => <span className="text-ink">{r.name}</span> },
  { key: "delivered", header: "Delivered", numeric: true, cell: (r) => formatCount(r.delivered ?? 0) },
  { key: "failed", header: "Not delivered", numeric: true, cell: (r) => formatCount(r.failed ?? 0) },
  { key: "success", header: "Success", numeric: true, cell: (r) => successText(r.delivered ?? 0, r.failed ?? 0) ?? "No trips" },
  { key: "minutes", header: "Average trip", numeric: true, className: "whitespace-nowrap", cell: (r) => (r.averageMinutes == null ? "" : `${r.averageMinutes} min`) },
  { key: "cash", header: "Cash collected", numeric: true, cell: (r) => formatMoney(r.cashCollected) },
  { key: "held", header: "Holds now", numeric: true, cell: (r) => formatMoney(r.cashHeld) },
];

/** How each rider did between two days. */
export function RiderPerformancePanel({ branchId, today }: { branchId: string; today: string }) {
  const [from, setFrom] = useState(`${today.slice(0, 8)}01`);
  const [to, setTo] = useState(today);
  const rows = useRiderPerformance(branchId, from, to);
  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap gap-3">
        <Field label="From"><DatePicker value={from} onChange={setFrom} max={to} /></Field>
        <Field label="To"><DatePicker value={to} onChange={setTo} min={from} max={today} /></Field>
      </div>
      {rows.isError ? <Callout tone="critical">{problemMessage(rows.error, "Couldn’t load the figures.")}</Callout> : <DataTable label="Rider performance" rows={rows.data ?? []} getKey={(r) => r.riderId ?? ""} columns={COLUMNS} loading={rows.isPending} emptyTitle="No riders yet." data-testid="rider-performance" />}
      <p className="text-[12.5px] text-ink-3">A trip runs from &ldquo;Out for delivery&rdquo; to &ldquo;Delivered&rdquo;. An order that failed counts against the rider who tried, even if someone else delivered it later.</p>
    </div>
  );
}
