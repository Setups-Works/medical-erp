"use client";

import { useState } from "react";
import Link from "next/link";
import { Badge, Button, Callout, Card, Field, Input, PageHeader, Skeleton, formatDate, formatMoney } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { usePostPurchaseInvoice, usePurchaseInvoice, useReversePurchaseInvoice } from "../entryQueries";

const LIST = "/purchase/invoices/";

/** A saved purchase invoice on the entry page: its lines and totals, Post for a draft, Reverse for a posted one. */
export function PurchaseInvoiceView({ id }: { id: string }) {
  const permissions = usePermissions();
  const invoice = usePurchaseInvoice(id);
  const post = usePostPurchaseInvoice(id);
  const reverse = useReversePurchaseInvoice(id);
  const [reason, setReason] = useState("");
  const d = invoice.data;

  if (invoice.isError) {
    return <Callout tone="critical" action={<Link href={LIST} className="underline">Back to purchase invoices</Link>}>{problemMessage(invoice.error, "Couldn't load this invoice.")}</Callout>;
  }
  if (!d) return <Skeleton className="h-64" />;

  const totals = [
    ["Discounts", d.discount],
    ["Taxable", d.taxable],
    ["CGST", d.cgst],
    ["SGST", d.sgst],
    ["IGST", d.igst],
    ["Freight", d.freight],
    ["Other charges", d.otherCharges],
    ["Round off", d.roundOff],
    ["Total", d.grandTotal],
  ] as const;

  return (
    <div className="flex flex-col gap-4" data-testid="purchase-view">
      <PageHeader eyebrow="Purchase" title={`Purchase invoice ${d.docNo}`} description={`${d.supplierName} · their invoice ${d.supplierInvoiceNo} of ${formatDate(d.supplierInvoiceDate ?? "")} · ${d.branchName}`} className="mb-0" actions={<Badge tint={d.status === "POSTED" ? "green" : d.status === "REVERSED" ? "amber" : "slate"}><span data-testid="purchase-status">{d.status}</span></Badge>} />
      {post.isError && <Callout tone="critical">{problemMessage(post.error, "Couldn't post the invoice.")}</Callout>}
      {reverse.isError && <Callout tone="critical">{problemMessage(reverse.error, "Couldn't reverse the invoice.")}</Callout>}
      {d.status === "REVERSED" && <Callout tone="warning">Reversed: {d.reverseReason}</Callout>}
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
        {(d.lines ?? []).map((l) => (
          <li key={l.lineNo} className="flex flex-wrap items-baseline gap-x-4 gap-y-1 px-4 py-3">
            <span className="min-w-0 flex-1 basis-56">
              <span className="block break-words text-[13.5px] font-medium text-ink">{l.itemName}</span>
              <span className="block text-[12.5px] text-ink-3">
                {`Batch ${l.batchNo} · exp ${l.expiry} · ${l.qty}${l.freeQty !== "0" ? ` + ${l.freeQty} free` : ""} × ${formatMoney(l.rate)} · MRP ${formatMoney(l.mrp)}`}
                {l.ptr && ` · PTR ${formatMoney(l.ptr)}`}
                {l.pts && ` · PTS ${formatMoney(l.pts)}`}
                {l.sellingRate && ` · selling ${formatMoney(l.sellingRate)}`}
                {` · GST ${l.gstRate}%`}
              </span>
            </span>
            <span className="font-mono tabular-nums text-ink">{formatMoney(l.total)}</span>
          </li>
        ))}
      </ul>
      <Card className="ml-auto flex w-full max-w-xs flex-col gap-1">
        {totals.map(([label, value]) => (
          <div key={label} className="flex justify-between gap-3 text-[13.5px]">
            <span className={label === "Total" ? "font-medium text-ink" : "text-ink-3"}>{label}</span>
            <span className="font-mono tabular-nums text-ink" data-testid={`total-${label.toLowerCase().replace(" ", "-")}`}>{formatMoney(value)}</span>
          </div>
        ))}
      </Card>
      {d.status === "DRAFT" && permissions.has("purchase.invoice.post") && (
        <Button className="self-start" loading={post.isPending} onClick={() => post.mutate(d.version ?? 0)} data-testid="purchase-post">
          Post into stock
        </Button>
      )}
      {d.status === "POSTED" && permissions.has("purchase.invoice.reverse") && (
        <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); reverse.mutate({ version: d.version ?? 0, reason }); }}>
          <Field label="Why reverse it?" className="min-w-0 flex-1 basis-56">
            <Input value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} data-testid="purchase-reason" />
          </Field>
          <Button type="submit" variant="outline" disabled={reason.trim().length < 3} loading={reverse.isPending} data-testid="purchase-reverse">
            Reverse invoice
          </Button>
        </form>
      )}
      <Link href={LIST} className="self-start text-[13px] underline underline-offset-2">Back to purchase invoices</Link>
    </div>
  );
}
