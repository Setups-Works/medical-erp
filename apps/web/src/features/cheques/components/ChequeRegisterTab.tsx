"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import type { ChequeLeaf } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataList, DatePicker, Field, FilterBar, Pagination, SearchInput, Segmented, formatDate, formatMoney, type DataColumn, type Tint } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { CHEQUE_PAGE_SIZE, useCancelCheque, useChequeRegister, useClearCheque } from "../queries";
import { ChequePrintSheet } from "./ChequePrintSheet";
import { ChequeReasonSheet } from "./ChequeReasonSheet";

const ALL = "ALL";
export const CHEQUE_STATUS: Record<string, { label: string; tint: Tint }> = {
  UNUSED: { label: "Unused", tint: "slate" },
  ISSUED: { label: "Issued", tint: "amber" },
  CLEARED: { label: "Cleared", tint: "green" },
  CANCELLED: { label: "Cancelled", tint: "red" },
  VOID: { label: "Void", tint: "slate" },
};

/** The register of cheques (ACC-16): every leaf that was written, cleared, cancelled or voided, with the amount still outstanding. Print, mark cleared and cancel from a row. */
export function ChequeRegisterTab({ canManage }: { canManage: boolean }) {
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [printId, setPrintId] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState<ChequeLeaf | null>(null);
  const list = useChequeRegister({ status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined }, page);
  const clear = useClearCheque();
  const cancel = useCancelCheque();
  useEffect(() => setPage(0), [status, q, from, to]);
  const d = list.data;
  const columns: DataColumn<ChequeLeaf>[] = [
    { id: "no", header: "Cheque no.", track: "110px", className: "font-mono text-[13px] font-medium text-ink", cell: (r) => r.number },
    { id: "payee", header: "Payee", track: "minmax(0,1.4fr)", className: "truncate", cell: (r) => <><span className="block truncate">{r.payee}</span><span className="block truncate text-[12px] text-ink-3">{r.bankName} ···· {r.accountLast4}{r.memo ? ` · ${r.memo}` : ""}</span></> },
    { id: "date", header: "Date", track: "110px", className: "text-ink-2", cell: (r) => formatDate(r.chequeDate ?? "") },
    { id: "amount", header: "Amount", track: "120px", className: "text-right tabular-nums", cell: (r) => formatMoney(r.amount) },
    { id: "status", header: "Status", track: "minmax(0,1fr)", cell: (r) => (<><Badge tint={CHEQUE_STATUS[r.status ?? ""]?.tint ?? "slate"}>{CHEQUE_STATUS[r.status ?? ""]?.label ?? r.status}</Badge>{r.reason && <span className="mt-0.5 block truncate text-[11.5px] text-ink-3">{r.reason}</span>}</>) },
    { id: "act", header: "", track: "minmax(0,1.4fr)", cell: (r) => (
      <span className="flex flex-wrap justify-end gap-1.5">
        {(r.status === "ISSUED" || r.status === "CLEARED") && <Button size="sm" variant="outline" onClick={() => setPrintId(r.id ?? null)} data-testid="cheque-print">Print</Button>}
        {canManage && r.status === "ISSUED" && <Button size="sm" variant="outline" onClick={() => clear.mutate({ id: r.id ?? "", version: r.version ?? 0 }, { onSuccess: () => toast.success(`Cheque ${r.number} marked cleared.`), onError: (e) => toast.error(problemMessage(e, "Couldn’t mark it cleared.")) })} data-testid="cheque-clear">Cleared</Button>}
        {canManage && r.status === "ISSUED" && <Button size="sm" variant="outline" onClick={() => setCancelling(r)} data-testid="cheque-cancel">Cancel</Button>}
      </span>) },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="cheque-register">
      <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
        {[["Issued, not cleared", String(d?.issued ?? 0)], ["Outstanding", formatMoney(d?.outstandingAmount ?? "0")], ["Cleared", String(d?.cleared ?? 0)], ["Cancelled", String(d?.cancelled ?? 0)]].map(([label, value]) => (
          <Card key={label} className="flex flex-col gap-0.5 p-3.5"><span className="text-[12px] text-ink-3">{label}</span><span className="text-[17px] font-semibold tabular-nums text-ink">{value}</span></Card>
        ))}
      </div>
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchInput value={search} onChange={setSearch} placeholder="Search payee, number or note" label="Search cheques" data-testid="cheque-search" />
        <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "All" }, { value: "ISSUED", label: "Issued" }, { value: "CLEARED", label: "Cleared" }, { value: "CANCELLED", label: "Cancelled" }, { value: "VOID", label: "Void" }]} />
      </div>
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }}>
        <Field label="Cheque date from" optional><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" /></Field>
        <Field label="to" optional><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" /></Field>
      </FilterBar>
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the register.")}</Callout> : (
        <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-mono text-[13px] font-medium">{r.number}</span><Badge tint={CHEQUE_STATUS[r.status ?? ""]?.tint ?? "slate"}>{CHEQUE_STATUS[r.status ?? ""]?.label ?? r.status}</Badge></span><span className="text-[12.5px] text-ink-2">{r.payee} · {formatMoney(r.amount)}</span>{columns.find((c) => c.id === "act")?.cell(r)}</>)} loading={list.isPending} emptyTitle="No cheque has been issued yet." data-testid="cheque-list" />
      )}
      <Pagination page={page} size={CHEQUE_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="cheques" />
      <ChequePrintSheet id={printId} onClose={() => setPrintId(null)} />
      <ChequeReasonSheet open={cancelling !== null} title={`Cancel cheque ${cancelling?.number ?? ""}`} confirmLabel="Cancel cheque" onClose={() => setCancelling(null)}
        run={(reason) => cancel.mutateAsync({ id: cancelling?.id ?? "", version: cancelling?.version ?? 0, reason }).then(() => toast.success("Cheque cancelled."))} />
    </div>
  );
}
