"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { PendingOrderRow, PickLine } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Input, Pagination, ReportPage, SearchInput, Select, Skeleton, formatDate, type DataColumn } from "@marunthagam/ui";
import { orderInvoiceForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { searchTerm } from "@/features/catalog/utils";
import { usePharmacists } from "@/features/compliance/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PENDING_PAGE_SIZE, useInvoiceOrder, usePendingOrders, usePickList, useSalesOrderOptions } from "../queries";
import { CancelSalesOrderDialog, type SalesOrderRef } from "./CancelSalesOrderDialog";

/**
 * Pending orders (/sales/orders?status=pending, WHS-02): confirmed orders with something still to send, oldest first, with how much is
 * invoiced. "Pick list" shows what to pick (earliest expiry first) and what is short; "Invoice" raises and posts a wholesale invoice for
 * what is ready now (partial fulfilment) and the rest stays a backorder; "Cancel backorder" cancels the order with a reason. The API limits
 * rows to the branches the person works at and checks every call (sales.order.view to see, sales.order.fulfil to pick and invoice).
 */
export function PendingOrdersScreen({ processing = false }: { processing?: boolean } = {}) {
  const permissions = usePermissions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("sales.order.view");
  const canFulfil = permissions.has("sales.order.fulfil");
  const canManage = permissions.has("sales.order.manage");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState<PendingOrderRow | null>(null);
  const [cancelling, setCancelling] = useState<SalesOrderRef | null>(null);
  const list = usePendingOrders({ q }, page, !denied);
  const options = useSalesOrderOptions(canManage);
  const header = processing
    ? { eyebrow: "Wholesale", title: "Sales order processing", description: "Work the confirmed orders: open the pick list, invoice what is ready, keep the rest as a backorder." }
    : { eyebrow: "Sales", title: "Pending orders", description: "Confirmed orders still to be sent: pick, invoice what is ready, keep the rest as a backorder." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see pending orders. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const columns: DataColumn<PendingOrderRow>[] = [
    { id: "no", header: "Order", track: "150px", cell: (r) => <span className="font-mono text-[13px]">{r.docNo}</span> },
    { id: "customer", header: "Customer", track: "minmax(0,1.5fr)", className: "truncate", cell: (r) => r.customerName },
    { id: "date", header: "Ordered", track: "130px", className: "text-ink-2", cell: (r) => `${formatDate(r.docDate ?? "")} (${r.ageDays}d)` },
    { id: "progress", header: "Invoiced", track: "130px", className: "text-right tabular-nums", cell: (r) => `${r.invoiced} of ${r.ordered}` },
    { id: "pending", header: "Pending", track: "110px", className: "text-right tabular-nums font-medium", cell: (r) => r.pending },
    { id: "status", header: "", track: "120px", cell: (r) => <Badge tint={r.status === "PARTIAL" ? "amber" : "slate"}>{r.status === "PARTIAL" ? "Backorder" : "Not started"}</Badge> },
    { id: "act", header: "", track: "90px", className: "text-right", cell: (r) => (canFulfil ? <Button variant="link" size="sm" className="h-auto p-0" onClick={() => setOpened(r)} data-testid="pend-open">Pick list</Button> : null) },
  ];
  const stacked = (r: PendingOrderRow) => (
    <>
      <span className="flex min-w-0 items-center gap-2"><span className="font-mono text-[13px]">{r.docNo}</span><Badge tint={r.status === "PARTIAL" ? "amber" : "slate"}>{r.status === "PARTIAL" ? "Backorder" : "Not started"}</Badge></span>
      <span className="text-[12.5px] text-ink-2">{r.customerName} · {formatDate(r.docDate ?? "")} ({r.ageDays} days)</span>
      <span className="text-[12px] tabular-nums text-ink-3">{r.invoiced} of {r.ordered} invoiced, {r.pending} pending</span>
      {canFulfil && <Button variant="link" size="sm" className="h-auto self-start p-0" onClick={() => setOpened(r)} data-testid="pend-open">Pick list</Button>}
    </>
  );
  return (
    <>
      <ReportPage
        {...header}
        filters={<SearchInput value={search} onChange={(v) => { setSearch(v); setPage(0); }} placeholder="Search order number or customer" label="Search pending orders" data-testid="pend-search" />}
        figures={list.data ? [{ label: "Orders to send", value: String(list.data.totalItems ?? 0) }, { label: "Lines pending on this page", value: String(list.data.backorderLines ?? 0) }] : undefined}
        footer={<Pagination page={page} size={PENDING_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="orders" />}
      >
        {list.isError ? (
          <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the pending orders.")}</Callout>
        ) : (
          <DataList items={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={stacked} loading={list.isPending} emptyTitle={q ? "No pending order matches." : "Nothing is pending. Every confirmed order has been invoiced."} data-testid="pend-list" />
        )}
      </ReportPage>
      <FormSheet open={opened !== null} title={opened ? `Pick list · ${opened.docNo}` : "Pick list"} onClose={() => setOpened(null)}>
        {opened && <PickSheet order={opened} canManage={canManage} onCancel={() => { setCancelling({ id: opened.id ?? "", docNo: opened.docNo ?? "", version: opened.version ?? 0 }); }} onDone={() => setOpened(null)} />}
      </FormSheet>
      <CancelSalesOrderDialog
        order={cancelling}
        reasonMax={options.data?.reasonMaxLength ?? 200}
        onClose={() => setCancelling(null)}
        onDone={(docNo) => { setCancelling(null); setOpened(null); toast.success(`Order ${docNo} cancelled. The backorder is released.`); }}
      />
    </>
  );
}

type Entry = { orderLineId: string; batchId: string; batchNo: string; itemName: string; qty: string; freeQty: string };

/** The pick list of one order, with the suggested batches filled in as the quantities to invoice (paid first, then free); change them to invoice less. */
function PickSheet({ order, canManage, onCancel, onDone }: { order: PendingOrderRow; canManage: boolean; onCancel: () => void; onDone: () => void }) {
  const pick = usePickList(order.id ?? null);
  const invoice = useInvoiceOrder();
  const key = useIdempotencyKey();
  const pharmacists = usePharmacists({ status: "ACTIVE" }, 0, true);
  const [chosen, setPharmacistId] = useState("");
  const pharmacistId = chosen || (pharmacists.data?.items?.find((p) => p.mine)?.id ?? "");
  const [edits, setEdits] = useState<Record<string, { qty?: string; freeQty?: string }>>({});
  const [error, setError] = useState<string | null>(null);
  const [fieldError, setFieldError] = useState<string | null>(null);
  const d = pick.data;
  if (pick.isError) return <Callout tone="critical">{problemMessage(pick.error, "Couldn’t open the pick list.")}</Callout>;
  if (!d) return <Skeleton className="h-48" />;

  // Suggested split of each line's allocations into paid then free.
  const entries: Entry[] = (d.lines ?? []).flatMap((l: PickLine) => {
    let paid = Number(l.pendingQty ?? 0);
    return (l.allocations ?? []).map((a) => {
      const take = Number(a.take ?? 0);
      const p = Math.min(paid, take);
      paid -= p;
      return { orderLineId: l.orderLineId ?? "", batchId: a.batchId ?? "", batchNo: a.batchNo ?? "", itemName: l.itemName ?? "", qty: String(p), freeQty: String(take - p) };
    });
  });
  const value = (e: Entry, f: "qty" | "freeQty") => edits[`${e.batchId}`]?.[f] ?? e[f];
  const submit = () => {
    setError(null);
    const rows = entries.map((e) => ({ orderLineId: e.orderLineId, batchId: e.batchId, qty: value(e, "qty"), freeQty: value(e, "freeQty") }));
    const check = orderInvoiceForm.safeParse({ pharmacistId, rows });
    if (!check.success) return setFieldError(check.error.issues[0]?.message ?? "Check the quantities.");
    setFieldError(null);
    invoice.mutate({ id: order.id ?? "", body: { pharmacistId, lines: rows.filter((r) => Number(r.qty || 0) > 0 || Number(r.freeQty || 0) > 0).map((r) => ({ orderLineId: r.orderLineId, batchId: r.batchId, qty: r.qty.trim() || undefined, freeQty: r.freeQty.trim() || undefined })) }, key: key.get() }, {
      onSuccess: (r) => { key.reset(); toast.success(r.fulfilled ? `Invoice ${r.invoiceNo} made. The order is fully invoiced.` : `Invoice ${r.invoiceNo} made. ${r.remaining} still pending.`); onDone(); },
      onError: (e) => setError(problemMessage(e, "Couldn’t make the invoice.")),
    });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="pick-detail">
      <p className="text-[13px] text-ink-2">{d.customerName} · {d.branchName}</p>
      {(d.lines ?? []).length === 0 && <Callout tone="success">Everything on this order has been invoiced.</Callout>}
      {(d.lines ?? []).map((l) => (
        <section key={l.orderLineId} className="flex flex-col gap-1 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="pick-line">
          <div className="flex items-baseline justify-between gap-2">
            <span className="text-[13.5px] font-medium text-ink">{l.itemName}</span>
            <span className="text-[12.5px] tabular-nums text-ink-2">{l.pending} to send ({l.pendingQty} + {l.pendingFree} free)</span>
          </div>
          {l.rack && <p className="text-[12.5px] text-ink-2" data-testid="pick-rack">{`Rack ${l.rack}`}</p>}
          {(l.allocations ?? []).map((a) => {
            const e = entries.find((x) => x.batchId === a.batchId && x.orderLineId === l.orderLineId)!;
            return (
              <div key={a.batchId} className="grid grid-cols-[minmax(0,1fr)_4.5rem_4.5rem] items-center gap-2 text-[12.5px]">
                <span className="truncate text-ink-3">{`${a.batchNo} · exp ${formatDate(a.expiryDate ?? "")} · ${a.onHand} on hand`}</span>
                <Input inputMode="decimal" className="text-right tabular-nums" aria-label={`Paid quantity from ${a.batchNo}`} value={value(e, "qty")} onChange={(ev) => setEdits((s) => ({ ...s, [a.batchId ?? ""]: { ...s[a.batchId ?? ""], qty: ev.target.value } }))} data-testid="pick-qty" />
                <Input inputMode="decimal" className="text-right tabular-nums" aria-label={`Free quantity from ${a.batchNo}`} value={value(e, "freeQty")} onChange={(ev) => setEdits((s) => ({ ...s, [a.batchId ?? ""]: { ...s[a.batchId ?? ""], freeQty: ev.target.value } }))} />
              </div>
            );
          })}
          {l.shortfall !== "0" && <p className="text-[12.5px] text-critical" data-testid="pick-short">{`${l.shortfall} not in stock: stays a backorder.`}</p>}
        </section>
      ))}
      {entries.length > 0 && (
        <>
          <Field label="Pharmacist on duty" required>
            <Select value={pharmacistId} onValueChange={setPharmacistId} options={(pharmacists.data?.items ?? []).map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))} placeholder="Choose the pharmacist" data-testid="pick-pharmacist" />
          </Field>
          {(fieldError || error) && <Callout tone="critical" data-testid="pick-error">{fieldError ?? error}</Callout>}
        </>
      )}
      <div className="flex flex-wrap justify-between gap-2">
        {canManage ? <Button variant="ghost" onClick={onCancel} data-testid="pick-cancel">Cancel backorder</Button> : <span />}
        <div className="flex gap-2">
          <Button variant="outline" onClick={() => window.print()}>Print</Button>
          {entries.length > 0 && <Button onClick={submit} loading={invoice.isPending} data-testid="pick-invoice">Invoice what is ready</Button>}
        </div>
      </div>
    </div>
  );
}
