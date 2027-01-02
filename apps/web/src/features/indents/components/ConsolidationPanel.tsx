"use client";

import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { IndentOptions } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, DatePicker, Dialog, DialogContent, EmptyState, Field, Input, Select, Skeleton, Textarea, formatDate } from "@marunthagam/ui";
import { indentOrderFormFor, indentReasonForm, type IndentOrderForm } from "@marunthagam/validation";
import { useSupplierPick } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { problemMessage } from "@/lib/problem";
import { useConsolidation, useDeclineLine, useOrderLines, useSendLines } from "../queries";
import { branchOptions, newKey } from "../utils";

/**
 * Head office's working list (PUR-20): every open line of every submitted indent, grouped by medicine with the outlets behind
 * each total and what the chosen warehouse holds. Tick lines, then put them on one supplier purchase order (summed per
 * medicine, a rate for each), or send the ticked lines of one outlet from the warehouse by stock transfer, or decline a line
 * with a reason. Needs purchase.indent.consolidate; the API checks every call.
 */
export function ConsolidationPanel({ options }: { options: IndentOptions | undefined }) {
  const warehouses = options?.warehouses ?? [];
  const [warehouse, setWarehouse] = useState(warehouses.find((b) => b.headOffice)?.id ?? warehouses[0]?.id ?? "");
  const q = useConsolidation(warehouse, true);
  const [ticked, setTicked] = useState<string[]>([]);
  const [dialog, setDialog] = useState<"order" | "send" | { decline: string } | null>(null);
  const items = q.data?.items ?? [];
  const tickedLines = useMemo(() => items.flatMap((i) => (i.outlets ?? []).filter((o) => ticked.includes(o.lineId ?? "")).map((o) => ({ ...o, itemId: i.itemId ?? "", itemName: i.itemName ?? "" }))), [items, ticked]);
  const toggle = (id: string) => setTicked((t) => (t.includes(id) ? t.filter((x) => x !== id) : [...t, id]));
  const toggleItem = (lineIds: string[]) => setTicked((t) => (lineIds.every((id) => t.includes(id)) ? t.filter((x) => !lineIds.includes(x)) : [...new Set([...t, ...lineIds])]));
  const outletsTicked = new Set(tickedLines.map((l) => l.indentId));

  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the open lines.")}</Callout>;

  return (
    <div className="flex flex-col gap-3" data-testid="consolidation">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-end sm:justify-between">
        <Field label="Warehouse" hint="What this branch holds is shown beside each medicine.">
          <Select value={warehouse} onValueChange={setWarehouse} options={branchOptions(warehouses, false)} placeholder="Choose a branch" data-testid="warehouse" />
        </Field>
        <div className="flex flex-wrap gap-2">
          <Button disabled={tickedLines.length === 0} onClick={() => setDialog("order")} data-testid="order-lines">
            Put on a purchase order
          </Button>
          <Button variant="outline" disabled={outletsTicked.size !== 1 || !warehouse} onClick={() => setDialog("send")} title={outletsTicked.size > 1 ? "Tick the lines of one indent at a time to send them." : undefined} data-testid="send-lines">
            Send from the warehouse
          </Button>
        </div>
      </div>
      {q.isPending ? (
        <Skeleton className="h-40" />
      ) : items.length === 0 ? (
        <EmptyState title="Nothing is waiting for head office." />
      ) : (
        <ul className="flex flex-col gap-3">
          {items.map((i) => {
            const ids = (i.outlets ?? []).map((o) => o.lineId ?? "");
            return (
              <Card key={i.itemId} className="flex flex-col gap-2 p-4" data-testid="consolidated-item">
                <div className="flex flex-wrap items-center gap-3">
                  <Checkbox checked={ids.every((id) => ticked.includes(id))} onChange={() => toggleItem(ids)} aria-label={`Select every line of ${i.itemName}`} />
                  <span className="min-w-0 flex-1 text-[14px] font-medium text-ink">{i.itemName}</span>
                  <span className="text-[13px] tabular-nums text-ink-3">Asked in all</span>
                  <span className="text-[15px] font-medium tabular-nums text-ink" data-testid="item-total">{i.totalQty}</span>
                  {i.onHand != null && <span className="text-[13px] tabular-nums text-ink-3">{`Warehouse holds ${i.onHand}`}</span>}
                </div>
                <ul className="flex flex-col divide-y divide-line">
                  {(i.outlets ?? []).map((o) => (
                    <li key={o.lineId} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-1.5 text-[13px]" data-testid="consolidated-outlet">
                      <Checkbox checked={ticked.includes(o.lineId ?? "")} onChange={() => toggle(o.lineId ?? "")} aria-label={`${i.itemName} for ${o.branchName}`} />
                      <span className="min-w-0 flex-1 text-ink">{o.branchName}</span>
                      <span className="font-mono text-[12px] text-ink-3">{o.indentNo}</span>
                      {o.neededBy && <span className="text-ink-3">{`by ${formatDate(o.neededBy)}`}</span>}
                      <span className="tabular-nums text-ink">{o.qty}</span>
                      <Button variant="ghost" size="sm" onClick={() => setDialog({ decline: o.lineId ?? "" })} data-testid="decline-line">
                        Decline
                      </Button>
                    </li>
                  ))}
                </ul>
              </Card>
            );
          })}
        </ul>
      )}
      <OrderDialog open={dialog === "order"} onClose={() => setDialog(null)} lines={tickedLines} options={options} onDone={() => { setTicked([]); setDialog(null); }} />
      <SendDialog open={dialog === "send"} onClose={() => setDialog(null)} lines={tickedLines} warehouse={warehouse} warehouseName={warehouses.find((b) => b.id === warehouse)?.name} onDone={() => { setTicked([]); setDialog(null); }} />
      <DeclineDialog lineId={typeof dialog === "object" && dialog ? dialog.decline : null} onClose={() => setDialog(null)} />
    </div>
  );
}

type Ticked = { lineId?: string; indentId?: string; indentNo?: string; branchName?: string; qty?: string; itemId: string; itemName: string };

function OrderDialog({ open, onClose, lines, options, onDone }: { open: boolean; onClose: () => void; lines: Ticked[]; options: IndentOptions | undefined; onDone: () => void }) {
  const itemIds = [...new Set(lines.map((l) => l.itemId))];
  const totals = itemIds.map((id) => ({ id, name: lines.find((l) => l.itemId === id)?.itemName ?? "", qty: lines.filter((l) => l.itemId === id).reduce((n, l) => n + Number(l.qty ?? 0), 0) }));
  const [error, setError] = useState<string | null>(null);
  const [key] = useState(newKey);
  const [supplierText, setSupplierText] = useState("");
  const [supplierName, setSupplierName] = useState("");
  const suppliers = useSupplierPick(supplierText);
  const order = useOrderLines();
  const branches = options?.warehouses ?? options?.branches ?? [];
  const form = useForm<IndentOrderForm>({
    resolver: zodResolver(indentOrderFormFor(itemIds)),
    defaultValues: { supplierId: "", deliveryBranchId: branches.find((b) => b.headOffice)?.id ?? branches[0]?.id ?? "", expectedDate: "", rates: {} },
    values: undefined,
  });
  const errors = form.formState.errors;

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      const res = await order.mutateAsync({ key, body: { lineIds: lines.map((l) => l.lineId ?? ""), supplierId: v.supplierId, deliveryBranchId: v.deliveryBranchId, expectedDate: v.expectedDate, rates: itemIds.map((id) => ({ itemId: id, rate: v.rates[id] ?? "" })) } });
      toast.success(`Purchase order ${res.purchaseOrderNo} made as a draft.`);
      onDone();
    } catch (e) {
      setError(problemMessage(e, "Couldn’t make the purchase order."));
    }
  });

  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      <DialogContent title="Put on a purchase order" description="One draft order to one supplier; quantities are added up per medicine.">
        <form onSubmit={submit} noValidate className="flex flex-col gap-3" data-testid="order-form">
          {error && <Callout tone="critical">{error}</Callout>}
          {supplierName ? (
            <div className="flex flex-wrap items-center gap-2 text-[13.5px]">
              <span className="text-[12.5px] text-ink-3">Supplier</span>
              <span className="font-medium text-ink" data-testid="order-supplier-name">{supplierName}</span>
              <Button type="button" variant="ghost" size="sm" onClick={() => { setSupplierName(""); form.setValue("supplierId", ""); }}>Change</Button>
            </div>
          ) : (
            <SearchPicker
              label="Supplier"
              placeholder="Search suppliers"
              testId="order-supplier"
              text={supplierText}
              onTextChange={setSupplierText}
              hits={suppliers.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: s.gstin }))}
              searching={suppliers.isFetching}
              browse={suppliers.browse}
              error={suppliers.isError ? problemMessage(suppliers.error, "Couldn’t load the suppliers.") : null}
              emptyText="No active supplier matches."
              emptyAdd="supplier"
              fieldError={errors.supplierId?.message}
              required
              onPick={(id) => {
                setSupplierName(suppliers.data?.items?.find((s) => s.id === id)?.name ?? "");
                setSupplierText("");
                form.setValue("supplierId", id, { shouldValidate: true });
              }}
            />
          )}
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Goods come to" error={errors.deliveryBranchId?.message}>
              <Controller control={form.control} name="deliveryBranchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branchOptions(branches, false)} placeholder="Choose a branch" data-testid="order-branch" />} />
            </Field>
            <Field label="Expected on" hint="Optional.">
              <Controller control={form.control} name="expectedDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value ?? ""} onChange={field.onChange} placeholder="No date" />} />
            </Field>
          </div>
          <ul className="flex flex-col gap-2" aria-label="Rate for each medicine">
            {totals.map((t) => (
              <li key={t.id} className="grid grid-cols-[minmax(0,1fr)_5rem_7rem] items-start gap-2 text-[13px]">
                <span className="pt-2 text-ink">{t.name}</span>
                <span className="pt-2 text-right tabular-nums text-ink-3">{t.qty}</span>
                <Field label={undefined} error={(errors.rates as Record<string, { message?: string }> | undefined)?.[t.id]?.message}>
                  <Input inputMode="decimal" className="text-right tabular-nums" placeholder="Rate" aria-label={`Rate for ${t.name}`} {...form.register(`rates.${t.id}`)} data-testid="order-rate" />
                </Field>
              </li>
            ))}
          </ul>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose}>Cancel</Button>
            <Button type="submit" loading={order.isPending} data-testid="order-submit">Make the order</Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}

function SendDialog({ open, onClose, lines, warehouse, warehouseName, onDone }: { open: boolean; onClose: () => void; lines: Ticked[]; warehouse: string; warehouseName?: string; onDone: () => void }) {
  const send = useSendLines();
  const [error, setError] = useState<string | null>(null);
  const [qty, setQty] = useState<Record<string, string>>({});
  const indentId = lines[0]?.indentId ?? "";
  const go = async () => {
    setError(null);
    try {
      const res = await send.mutateAsync({ indentId, fromBranchId: warehouse, lines: lines.map((l) => ({ lineId: l.lineId ?? "", qty: qty[l.lineId ?? ""] || undefined })) });
      toast.success(`Stock transfer ${res.stockTransferNo} sent. It is in transit until the outlet receives it.`);
      onDone();
    } catch (e) {
      setError(problemMessage(e, "Couldn’t send the stock."));
    }
  };
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      <DialogContent title={`Send to ${lines[0]?.branchName ?? "the outlet"}`} description={`From ${warehouseName ?? "the warehouse"}, earliest expiry first. Leave a quantity empty to send what was asked; a smaller number sends less.`}>
        <div className="flex flex-col gap-3" data-testid="send-form">
          {error && <Callout tone="critical">{error}</Callout>}
          <ul className="flex flex-col gap-2">
            {lines.map((l) => (
              <li key={l.lineId} className="grid grid-cols-[minmax(0,1fr)_4rem_6rem] items-center gap-2 text-[13px]">
                <span className="text-ink">{l.itemName}</span>
                <span className="text-right tabular-nums text-ink-3">{l.qty}</span>
                <Input inputMode="decimal" className="text-right tabular-nums" placeholder={l.qty} aria-label={`Quantity to send of ${l.itemName}`} value={qty[l.lineId ?? ""] ?? ""} onChange={(e) => setQty((q) => ({ ...q, [l.lineId ?? ""]: e.target.value }))} />
              </li>
            ))}
          </ul>
          <div className="flex justify-end gap-2">
            <Button variant="outline" onClick={onClose}>Cancel</Button>
            <Button onClick={() => void go()} loading={send.isPending} data-testid="send-submit">Send the stock</Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}

function DeclineDialog({ lineId, onClose }: { lineId: string | null; onClose: () => void }) {
  const decline = useDeclineLine();
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | undefined>();
  const go = () => {
    const check = indentReasonForm.safeParse({ reason });
    if (!check.success || !lineId) {
      setError(check.success ? undefined : check.error.issues[0]?.message);
      return;
    }
    decline.mutate({ lineId, reason: check.data.reason }, {
      onSuccess: () => {
        toast.success("Line declined.");
        setReason("");
        setError(undefined);
        onClose();
      },
      onError: (e) => setError(problemMessage(e, "Couldn’t decline the line.")),
    });
  };
  return (
    <Dialog open={lineId !== null} onOpenChange={(o) => !o && onClose()}>
      <DialogContent title="Decline this line" description="The outlet sees your reason on its indent.">
        <div className="flex flex-col gap-3" data-testid="decline-form">
          <Field label="Reason" error={error}>
            <Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="decline-reason" />
          </Field>
          <div className="flex justify-end gap-2">
            <Button variant="outline" onClick={onClose}>Cancel</Button>
            <Button onClick={go} loading={decline.isPending} data-testid="decline-submit">Decline</Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
