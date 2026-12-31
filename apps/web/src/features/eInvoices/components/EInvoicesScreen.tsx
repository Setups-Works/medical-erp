"use client";

import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import type { EInvoiceBulk, EInvoiceRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DataList, DatePicker, Field, Pagination, ReportPage, SearchInput, Segmented, formatDate, formatMoney, type DataColumn, type Tint } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { EINVOICE_PAGE_SIZE, useEInvoices, useMakeEInvoices } from "../queries";

const ALL = "ALL";
const STATUS: Record<string, { label: string; tint: Tint }> = { PENDING: { label: "To make", tint: "amber" }, MADE: { label: "Made", tint: "green" }, NOT_REGISTERED: { label: "Not needed", tint: "slate" }, CANCELLED: { label: "Cancelled", tint: "slate" } };

/**
 * E-invoice management (/gst/e-invoices, WHS-06 / GST-06): the posted wholesale invoices and where each stands: made (has an IRN), to make (a registered
 * customer, no IRN yet) or not needed (the customer has no GSTIN). Whether e-invoicing applies to your turnover, is switched on and which provider is set up
 * come from Settings and are shown above the list. "Make the e-invoices" works through the ticked invoices one by one and says for each what happened.
 * Needs sales.invoice.view; making needs sales.invoice.einvoice. Marunthagam prepares e-invoices; it does not claim to file anything.
 */
export function EInvoicesScreen() {
  const permissions = usePermissions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("sales.invoice.view");
  const [status, setStatus] = useState("PENDING");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [picked, setPicked] = useState<string[]>([]);
  const [outcome, setOutcome] = useState<EInvoiceBulk | null>(null);
  const list = useEInvoices({ status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined }, page, !denied);
  const make = useMakeEInvoices();
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
    setPicked([]);
  };
  const header = { eyebrow: "GST & compliance", title: "E-invoices", description: "Which wholesale invoices have an IRN and QR, and which still need one." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see e-invoices. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const s = d?.summary;
  const canMake = s?.canMake ?? false;
  const toggle = (id: string) => setPicked((p) => (p.includes(id) ? p.filter((x) => x !== id) : [...p, id]));
  const columns: DataColumn<EInvoiceRow>[] = [
    ...(canMake ? [{ id: "pick", header: "", track: "40px", cell: (r: EInvoiceRow) => (r.status === "PENDING" ? <Checkbox checked={picked.includes(r.id ?? "")} onChange={() => toggle(r.id ?? "")} aria-label={`Select ${r.docNo}`} data-testid="ei-pick" /> : null) }] : []),
    { id: "no", header: "Invoice", track: "150px", cell: (r) => <Link href={`/wholesale/invoices/detail/?id=${encodeURIComponent(r.id ?? "")}`} className="font-mono text-[13px] text-ink underline underline-offset-4" data-testid="ei-open">{r.docNo}</Link> },
    { id: "date", header: "Date", track: "110px", className: "text-ink-2", cell: (r) => formatDate(r.docDate ?? "") },
    { id: "customer", header: "Customer", track: "minmax(0,1.5fr)", className: "truncate", cell: (r) => <><span className="block truncate">{r.customerName ?? "Walk-in"}</span><span className="block font-mono text-[12px] text-ink-3">{r.buyerGstin}</span></> },
    { id: "total", header: "Total", track: "120px", className: "text-right tabular-nums", cell: (r) => formatMoney(r.grandTotal) },
    { id: "status", header: "E-invoice", track: "minmax(0,1.2fr)", cell: (r) => (<><Badge tint={STATUS[r.status ?? ""]?.tint ?? "slate"}>{STATUS[r.status ?? ""]?.label ?? r.status}</Badge>{r.irn && <span className="mt-0.5 block truncate font-mono text-[11.5px] text-ink-3">{r.irn}</span>}</>) },
  ];
  const stacked = (r: EInvoiceRow) => (
    <>
      <span className="flex items-center gap-2">
        {canMake && r.status === "PENDING" && <Checkbox data-testid="ei-pick" checked={picked.includes(r.id ?? "")} onChange={() => toggle(r.id ?? "")} aria-label={`Select ${r.docNo}`} />}
        <Link href={`/wholesale/invoices/detail/?id=${encodeURIComponent(r.id ?? "")}`} className="font-mono text-[13px] underline underline-offset-4">{r.docNo}</Link>
        <Badge tint={STATUS[r.status ?? ""]?.tint ?? "slate"}>{STATUS[r.status ?? ""]?.label ?? r.status}</Badge>
      </span>
      <span className="text-[12.5px] text-ink-2">{r.customerName ?? "Walk-in"} · {formatDate(r.docDate ?? "")} · {formatMoney(r.grandTotal)}</span>
    </>
  );
  const run = () => {
    setOutcome(null);
    make.mutate(picked, {
      onSuccess: (r) => { setOutcome(r); setPicked([]); toast[r.failed ? "warning" : "success"](r.failed ? `${r.made} made, ${r.failed} refused.` : `${r.made} e-invoice${r.made === 1 ? "" : "s"} made.`); },
      onError: (e) => toast.error(problemMessage(e, "Couldn’t make the e-invoices.")),
    });
  };
  return (
    <ReportPage
      {...header}
      actions={canMake ? <Button onClick={run} loading={make.isPending} disabled={picked.length === 0} data-testid="ei-make">{picked.length ? `Make ${picked.length} e-invoice${picked.length === 1 ? "" : "s"}` : "Make the e-invoices"}</Button> : undefined}
      filters={
        <div className="flex flex-col gap-2">
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
            <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search invoice number or customer" label="Search e-invoices" data-testid="ei-search" />
            <Segmented aria-label="State" value={status} onValueChange={reset(setStatus)} options={[{ value: "PENDING", label: "To make" }, { value: "MADE", label: "Made" }, { value: "NOT_REGISTERED", label: "Not needed" }, ...(s?.cancelled ? [{ value: "CANCELLED", label: "Cancelled" }] : []), { value: ALL, label: "All" }]} />
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <Field label="From"><DatePicker value={from} onChange={reset(setFrom)} max={to || undefined} placeholder="Any date" /></Field>
            <Field label="To"><DatePicker value={to} onChange={reset(setTo)} min={from || undefined} placeholder="Any date" /></Field>
          </div>
        </div>
      }
      figures={s ? [{ label: "To make", value: String(s.pending ?? 0) }, { label: "Made", value: String(s.made ?? 0) }, { label: "Not needed", value: String(s.notRegistered ?? 0), hint: "Customer has no GSTIN" }] : undefined}
      footer={<Pagination page={page} size={EINVOICE_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="invoices" />}
    >
      <div className="flex flex-col gap-3">
        {s && (
          <Callout tone={s.enabled ? "info" : "warning"} data-testid="ei-config">
            {s.enabled ? `E-invoicing is on (provider: ${s.provider}). ` : "E-invoicing is switched off in Settings, so none can be made. "}
            {s.applicable ? `Your turnover (${s.turnoverCrore} crore) is above the ${s.thresholdCrore} crore limit, so it applies to you.` : `Your turnover (${s.turnoverCrore} crore) is not above the ${s.thresholdCrore} crore limit; check it in Settings.`}
            {s.provider === "TEST" ? " The test provider makes test IRNs that are not registered with the government portal." : ""}
          </Callout>
        )}
        {outcome && (
          <Callout tone={outcome.failed ? "warning" : "success"} data-testid="ei-outcome">
            {`${outcome.made} made, ${outcome.failed} refused.`}
            {(outcome.results ?? []).filter((r) => !r.ok).map((r) => <span key={r.invoiceId} className="block">{r.message}</span>)}
          </Callout>
        )}
        {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the e-invoices.")}</Callout> : <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={stacked} loading={list.isPending} emptyTitle={status === "PENDING" ? "Nothing waits for an e-invoice." : "No invoice matches."} data-testid="ei-list" />}
      </div>
    </ReportPage>
  );
}
