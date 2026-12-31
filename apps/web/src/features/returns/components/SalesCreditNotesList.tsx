"use client";

import type { SalesCreditNoteSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { customerLabel } from "../salesReturnUtils";
import { SALES_CREDIT_NOTE_EMPTY, SALES_CREDIT_NOTE_EMPTY_FILTERED, settleText } from "../salesCreditNoteUtils";
import { returnStatus } from "../utils";

type Props = {
  rows: SalesCreditNoteSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  onOpen: (row: SalesCreditNoteSummary) => void;
};

/**
 * The credit notes as a table from 768 px (the number opens the drawer) and as cards below that. Read only: amounts are
 * printed from the API's decimal text, the status and the settlement are words, a walk-in reads "Walk-in customer". The
 * return and invoice numbers are plain text: there is no details page for either to link to yet.
 */
export function SalesCreditNotesList({ rows, loading, filtered, showBranch, onOpen }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? SALES_CREDIT_NOTE_EMPTY_FILTERED : SALES_CREDIT_NOTE_EMPTY;

  const open = (r: SalesCreditNoteSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" data-testid="scn-open" aria-label={`Open ${r.creditNoteNo}`}>
      {r.creditNoteNo}
    </Button>
  );
  const badge = (r: SalesCreditNoteSummary) => {
    const s = returnStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };
  const customer = (r: SalesCreditNoteSummary) => <span className={r.customerName ? "truncate text-ink" : "truncate text-ink-3"}>{customerLabel(r.customerName)}</span>;
  const plain = (v: string | null | undefined) => (v ? <span className="font-mono text-[13px]">{v}</span> : <span className="text-ink-4">None</span>);

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="scn-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="scn-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.net)}</span>
            </span>
            <span className="text-[13.5px]">{customer(r)}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.noteDate), settleText(r.settleLabel), r.salesReturnNo ? `Return ${r.salesReturnNo}` : null, r.salesInvoiceNo ? `Invoice ${r.salesInvoiceNo}` : null, showBranch ? r.branchName : null].filter(Boolean).join(" · ")}
            </span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<SalesCreditNoteSummary>[] = [
    { key: "creditNoteNo", header: "Credit note no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.noteDate) },
    { key: "customer", header: "Customer", cell: customer },
    { key: "return", header: "Sales return", cell: (r) => plain(r.salesReturnNo) },
    { key: "invoice", header: "Against invoice", cell: (r) => plain(r.salesInvoiceNo) },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: SalesCreditNoteSummary) => r.branchName }] : []),
    { key: "settle", header: "Settlement", cell: (r) => <span className={r.settleLabel ? "text-ink" : "text-ink-3"}>{settleText(r.settleLabel)}</span> },
    { key: "net", header: "Net", numeric: true, cell: (r) => formatMoney(r.net) },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label="Credit notes" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="scn-table" />;
}
