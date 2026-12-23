"use client";

import { useState } from "react";
import Link from "next/link";
import { Badge, Button, Callout, Card, Field, Input, PageHeader, Skeleton, TBody, THead, Table, Td, Th, Tr, formatDate, formatMoney } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PurchaseAttachments } from "./PurchaseAttachments";
import { usePostPurchaseInvoice, usePurchaseInvoice, useReversePurchaseInvoice } from "../entryQueries";

const LIST = "/purchase/invoices/";
const DEVIATION: Record<string, string> = {
  RATE_ABOVE_CONTRACT: "rate is above the contract rate",
  DISCOUNT_BELOW_CONTRACT: "discount % is below the contract discount",
  FREE_QTY_BELOW_CONTRACT: "free quantity is below the contract scheme",
};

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

  const facts = [
    ["Supplier", d.supplierName],
    ["Supplier invoice number", d.supplierInvoiceNo],
    ["Supplier invoice date", d.supplierInvoiceDate ? formatDate(d.supplierInvoiceDate) : ""],
    ["Received into", d.branchName],
    ["Entered on", d.docDate ? formatDate(d.docDate) : ""],
    ["Notes", d.notes],
  ].filter(([, v]) => v);

  return (
    <div className="flex flex-col gap-4" data-testid="purchase-view">
      <PageHeader eyebrow="Purchase · supplier bills" title={`Purchase invoice ${d.docNo}`} className="mb-0" actions={<Badge tint={d.status === "POSTED" ? "green" : d.status === "REVERSED" ? "amber" : "slate"}><span data-testid="purchase-status">{d.status}</span></Badge>} />
      {d.status === "DRAFT" && (
        <Callout
          tone="warning"
          action={
            permissions.has("purchase.invoice.post") ? (
              <Button size="sm" loading={post.isPending} onClick={() => post.mutate(d.version ?? 0)} data-testid="purchase-post">
                Post into stock
              </Button>
            ) : undefined
          }
        >
          <span data-testid="purchase-draft-note">
            {`Not in stock yet. This is a draft: its quantities are added when it is posted.${permissions.isPending || permissions.has("purchase.invoice.post") ? "" : " Ask someone who can post purchase invoices."}`}
          </span>
        </Callout>
      )}
      {d.supplierGstWarning && <Callout tone="warning"><span data-testid="purchase-gst-warning">{d.supplierGstWarning}</span></Callout>}
      {(d.possibleDuplicates ?? []).length > 0 && (
        <Callout tone="warning"><span data-testid="purchase-lookalike">{`This looks like a bill already entered: ${(d.possibleDuplicates ?? []).join(", ")}. Check it isn't the same one.`}</span></Callout>
      )}
      {(d.deviations ?? []).length > 0 && (
        <Callout tone="warning">
          <ul data-testid="purchase-deviations" className="flex flex-col gap-0.5">
            {(d.deviations ?? []).map((v, i) => (
              <li key={i}>{`Line ${v.lineNo}: ${DEVIATION[v.kind ?? ""] ?? v.kind} (contract ${v.expected}, bill ${v.actual}).`}</li>
            ))}
          </ul>
        </Callout>
      )}
      {post.isError && <Callout tone="critical">{problemMessage(post.error, "Couldn't post the invoice.")}</Callout>}
      {reverse.isError && <Callout tone="critical">{problemMessage(reverse.error, "Couldn't reverse the invoice.")}</Callout>}
      {d.status === "REVERSED" && <Callout tone="warning">Reversed: {d.reverseReason}</Callout>}
      <Card>
        <dl className="grid gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4">
          {facts.map(([label, value]) => (
            <div key={label} className="min-w-0">
              <dt className="text-[12.5px] text-ink-3">{label}</dt>
              <dd className="mt-0.5 text-[13.5px] break-words text-ink">{value}</dd>
            </div>
          ))}
        </dl>
      </Card>
      <Table aria-label="Purchase lines">
        <THead>
          <tr>
            <Th>#</Th>
            <Th>Item</Th>
            <Th>Batch</Th>
            <Th>Expiry</Th>
            <Th numeric>Qty</Th>
            <Th numeric>Free</Th>
            <Th numeric>MRP</Th>
            <Th numeric>Rate</Th>
            <Th numeric>Scheme %</Th>
            <Th numeric>Disc %</Th>
            <Th numeric>GST</Th>
            <Th numeric>Taxable</Th>
            <Th numeric>Amount</Th>
          </tr>
        </THead>
        <TBody>
          {(d.lines ?? []).map((l) => {
            const prices = [l.ptr && `PTR ${formatMoney(l.ptr)}`, l.pts && `PTS ${formatMoney(l.pts)}`, l.sellingRate && `Selling ${formatMoney(l.sellingRate)}`].filter(Boolean).join(" · ");
            return (
              <Tr key={l.lineNo}>
                <Td className="font-mono text-[12px] text-ink-4">{l.lineNo}</Td>
                <Td className="min-w-44 py-2">
                  <span className="block font-medium break-words">{l.itemName}</span>
                  {prices && <span className="block text-[12px] text-ink-3">{prices}</span>}
                </Td>
                <Td className="font-mono">{l.batchNo}</Td>
                <Td className="font-mono">{l.expiry}</Td>
                <Td numeric>{l.qty}</Td>
                <Td numeric>{l.freeQty}</Td>
                <Td numeric>{formatMoney(l.mrp)}</Td>
                <Td numeric>{formatMoney(l.rate)}</Td>
                <Td numeric>{l.schemePct || "0"}</Td>
                <Td numeric>{l.discountPct || "0"}</Td>
                <Td numeric>{l.gstRate}%</Td>
                <Td numeric>{formatMoney(l.taxable)}</Td>
                <Td numeric className="font-medium">{formatMoney(l.total)}</Td>
              </Tr>
            );
          })}
        </TBody>
      </Table>
      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_400px]">
        <PurchaseAttachments invoiceId={id} />
        <Card>
          <h2 className="mb-2.5 text-[14px] font-medium text-ink">Totals</h2>
          <dl>
            {totals.map(([label, value]) => (
              <div key={label} className={label === "Total" ? "mt-2 flex items-baseline justify-between gap-3 border-t border-line pt-3" : "flex justify-between gap-3 py-1 text-[13px]"}>
                <dt className={label === "Total" ? "text-[13.5px] font-medium text-ink" : "text-ink-3"}>{label}</dt>
                <dd className={label === "Total" ? "font-display text-[24px] font-semibold tabular-nums text-ink" : "font-mono tabular-nums text-ink"} data-testid={`total-${label.toLowerCase().replace(" ", "-")}`}>{formatMoney(value)}</dd>
              </div>
            ))}
          </dl>
        </Card>
      </div>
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
