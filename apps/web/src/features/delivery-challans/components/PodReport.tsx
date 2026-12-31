"use client";

import { useState } from "react";
import type { PodRow } from "@marunthagam/api-client";
import { Badge, Callout, DataList, DatePicker, Field, FilterBar, Pagination, Segmented, formatDate, type DataColumn } from "@marunthagam/ui";
import { podFilter } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { POD_PAGE_SIZE, usePodReport } from "../queries";

const ALL = "ALL";
const COLUMNS: DataColumn<PodRow>[] = [
  { id: "no", header: "Challan", track: "minmax(0,1fr)", className: "font-mono text-[13px] font-medium text-ink", cell: (r) => r.docNo },
  { id: "customer", header: "Customer", track: "minmax(0,1.4fr)", className: "truncate", cell: (r) => r.customerName },
  { id: "lr", header: "L.R. / transporter", track: "minmax(0,1.2fr)", className: "truncate text-ink-2", cell: (r) => [r.lrNo, r.transporterName].filter(Boolean).join(" · ") || "Own delivery" },
  { id: "sent", header: "Dispatched", track: "110px", className: "text-ink-2", cell: (r) => formatDate(r.dispatchedAt ?? "") },
  { id: "got", header: "Acknowledged", track: "minmax(0,1.2fr)", cell: (r) => (r.state === "DELIVERED" ? <span>{formatDate(r.deliveredAt ?? "")} · {r.receivedBy}</span> : <Badge tint="amber">Awaiting</Badge>) },
  { id: "days", header: "Days", track: "70px", className: "text-right tabular-nums", cell: (r) => String(r.days ?? 0) },
];

/**
 * The delivery acknowledgement (POD) register (WHS-20): every dispatched challan, awaiting acknowledgement (oldest first, days since dispatch) or
 * delivered (who received it, days taken). Needs sales.challan.view. Acknowledging is "Mark delivered" on the challan.
 */
export function PodReport() {
  const [state, setState] = useState("AWAITING");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const check = podFilter.safeParse({ from, to });
  const dateError = check.success ? undefined : check.error.issues[0]?.message;
  const q = usePodReport({ state: state === ALL ? undefined : state, from: dateError ? undefined : from || undefined, to: dateError ? undefined : to || undefined }, page);
  const d = q.data;
  const reset = <T,>(set: (v: T) => void) => (v: T) => { set(v); setPage(0); };
  return (
    <div className="flex flex-col gap-3" data-testid="pod-report">
      <Segmented aria-label="Acknowledgement" value={state} onValueChange={reset(setState)} options={[{ value: "AWAITING", label: `Awaiting${d?.summary ? ` (${d.summary.awaiting})` : ""}` }, { value: "DELIVERED", label: `Delivered${d?.summary ? ` (${d.summary.delivered})` : ""}` }, { value: ALL, label: "All" }]} />
      <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }}>
        <Field label="Challan from" optional><DatePicker value={from} onChange={reset(setFrom)} max={to || undefined} placeholder="Any date" /></Field>
        <Field label="Challan to" optional error={dateError}><DatePicker value={to} onChange={reset(setTo)} min={from || undefined} placeholder="Any date" /></Field>
      </FilterBar>
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the acknowledgements.")}</Callout> : <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={COLUMNS} stacked={(r) => (<><span className="font-mono text-[13px] font-medium">{r.docNo}</span><span className="text-[12.5px] text-ink-2">{r.customerName} · {r.state === "DELIVERED" ? `received by ${r.receivedBy}` : "awaiting"} · {r.days} days</span></>)} loading={q.isPending} emptyTitle={state === "AWAITING" ? "Every dispatched challan is acknowledged." : "Nothing to show."} data-testid="pod-list" />}
      <Pagination page={page} size={POD_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={q.isFetching} noun="challans" />
    </div>
  );
}
