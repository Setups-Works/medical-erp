"use client";

import type { DeliveryChallanSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { canCancelChallan, canDeliver, canDispatch, canInvoiceChallan, canUpdateLr, challanStatus } from "../utils";

export type ChallanRowAction = "dispatch" | "lr" | "deliver" | "cancel";

type Props = {
  rows: DeliveryChallanSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  canManage: boolean;
  /** The dispatch register shows the parcel and transport columns; the challan list keeps to the document. */
  register: boolean;
  onOpen: (row: DeliveryChallanSummary) => void;
  onAction: (action: ChallanRowAction, row: DeliveryChallanSummary) => void;
};

/** Challans as a table from 768 px (number opens the drawer) and as cards below that. Same actions in both. */
export function ChallansList({ rows, loading, filtered, showBranch, canManage, register, onOpen, onAction }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No delivery challans match." : register ? "Nothing to dispatch yet." : "No delivery challans yet.";

  const actions = (r: DeliveryChallanSummary) => {
    if (!canManage) return null;
    const items: [ChallanRowAction, string, boolean][] = [
      ["dispatch", "Dispatch", canDispatch(r.status)],
      ["lr", r.lrNo ? "Change L.R." : "Add L.R.", canUpdateLr(r.status)],
      ["deliver", "Delivered", canDeliver(r.status)],
      ["cancel", "Cancel", canCancelChallan(r.status)],
    ];
    const shown = items.filter(([, , on]) => on);
    if (shown.length === 0) return null;
    return (
      <span className="flex flex-wrap justify-end gap-1">
        {shown.map(([action, label]) => (
          <Button key={action} variant="ghost" size="sm" onClick={() => onAction(action, r)} aria-label={`${label} ${r.docNo}`} data-testid={`dc-${action}`}>
            {label}
          </Button>
        ))}
      </span>
    );
  };
  const open = (r: DeliveryChallanSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" data-testid="dc-open" aria-label={`Open ${r.docNo}`}>
      {r.docNo}
    </Button>
  );
  const badge = (r: DeliveryChallanSummary) => {
    const s = challanStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="dc-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="dc-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto text-[13px] text-ink-3">{r.parcels} {r.parcels === 1 ? "parcel" : "parcels"}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.customerName}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.docDate), `Order ${r.orderNo}`, showBranch ? r.branchName : null, r.transporterName, r.vehicleNo, r.lrNo ? `L.R. ${r.lrNo}` : null, r.invoiceNo ? `Invoice ${r.invoiceNo}` : null].filter(Boolean).join(" · ")}
            </span>
            {actions(r)}
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<DeliveryChallanSummary>[] = [
    { key: "docNo", header: "Challan no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "customer", header: "Customer", cell: (r) => r.customerName },
    { key: "order", header: "Order", cell: (r) => <span className="font-mono text-[13px]">{r.orderNo}</span> },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: DeliveryChallanSummary) => r.branchName }] : []),
    { key: "parcels", header: "Parcels", numeric: true, cell: (r) => r.parcels },
    ...(register
      ? [
          { key: "transport", header: "Transporter", cell: (r: DeliveryChallanSummary) => r.transporterName ?? <span className="text-ink-4">{r.dispatchedAt ? "Own delivery" : "Not dispatched"}</span> },
          { key: "vehicle", header: "Vehicle", cell: (r: DeliveryChallanSummary) => r.vehicleNo ?? <span className="text-ink-4">—</span> },
          { key: "lr", header: "L.R. no.", cell: (r: DeliveryChallanSummary) => r.lrNo ?? <span className="text-ink-4">{r.dispatchedAt ? "Not added" : "—"}</span> },
        ]
      : [
          { key: "lines", header: "Lines", numeric: true, cell: (r: DeliveryChallanSummary) => r.lineCount },
          { key: "invoice", header: "Invoice", cell: (r: DeliveryChallanSummary) => (r.invoiceNo ? <span className="font-mono text-[13px]">{r.invoiceNo}</span> : <span className="text-ink-4">{canInvoiceChallan(r) ? "Not invoiced" : "—"}</span>) },
        ]),
    { key: "status", header: "Status", cell: badge },
  ];
  if (canManage) columns.push({ key: "actions", header: <span className="sr-only">Actions</span>, cell: (r) => actions(r) });
  return <DataTable label={register ? "Dispatch register" : "Delivery challans"} rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="dc-table" />;
}
