"use client";

import { Controller, type UseFormReturn } from "react-hook-form";
import type { ItemDetail, SalesInvoiceQuote } from "@marunthagam/api-client";
import { Button, Input, Select, formatMoney } from "@marunthagam/ui";
import type { SalesInvoiceCreateValues } from "@marunthagam/validation";
import { LinesTable, type LineColumn } from "@/components/LinesTable";
import { packExpiry, qtyText, type BilledBatch } from "../invoiceTotals";

const SECTIONS = [
  { value: "SALE", label: "Sale" },
  { value: "REPLACEMENT", label: "Replacement" },
];
type Cell = "qty" | "freeQty" | "discountPct" | "cashDiscountPct" | "specialDiscountPct";
type Row = { id: string; itemId: string; batchId: string };
type Props = {
  form: UseFormReturn<SalesInvoiceCreateValues>;
  rows: Row[];
  picked: Readonly<Record<string, BilledBatch>>;
  items: Map<string, ItemDetail>;
  quote?: SalesInvoiceQuote;
  /** Per line, why it asks for more than the batch holds; "" when it fits. */
  short: string[];
  usual: { discountPct?: string; cashDiscountPct?: string; specialDiscountPct?: string };
  /** Show the cash and special discounts and the Sale / Replacement choice too. */
  more: boolean;
  onRemove: (index: number) => void;
  onDone: () => void;
};

/** The lines of a sales invoice: what is typed (quantity, free goods, discount) beside what the server works out (rate, GST, amounts). */
export function InvoiceLines({ form, rows, picked, items, quote, short, usual, more, onRemove, onDone }: Props) {
  const { errors } = form.formState;
  const nameOf = (r: Row) => picked[r.batchId]?.itemName ?? "";
  const cell = (field: Cell, label: string, width: string, placeholder?: string) => (r: Row, i: number) => (
    <Input inputMode="decimal" autoComplete="off" aria-label={`${label}, line ${i + 1}, ${nameOf(r)}`} aria-invalid={errors.lines?.[i]?.[field] || (field === "qty" && short[i]) ? true : undefined} placeholder={placeholder} className={width} {...form.register(`lines.${i}.${field}`)} data-testid={`line-${i}-${field}`} />
  );
  const of = (i: number) => quote?.lines?.[i];
  const tax = quote?.interState ? "IGST" : "C+S";

  const columns: LineColumn<Row>[] = [
    {
      key: "item",
      header: "Item",
      cell: (r, i) => {
        const item = items.get(r.itemId);
        const about = [item?.packLabel, item?.manufacturerName, item?.hsnCode && `HSN ${item.hsnCode}`].filter(Boolean).join(" · ");
        const b = picked[r.batchId];
        const e = errors.lines?.[i];
        const message = e?.qty?.message ?? e?.freeQty?.message ?? e?.discountPct?.message ?? e?.cashDiscountPct?.message ?? e?.specialDiscountPct?.message ?? e?.batchId?.message ?? short[i];
        return (
          <>
            <span className="block">{nameOf(r)}</span>
            {about && <span className="block text-[12px] font-normal text-ink-3">{about}</span>}
            <span className="block font-mono text-[12px] font-normal text-ink-3">{b?.batchNo} · {packExpiry(b?.expiryDate)} · stock {qtyText(b?.onHand)}</span>
            {message && <span role="alert" className="block text-[12px] font-normal text-critical" data-testid="wi-line-error">{message}</span>}
          </>
        );
      },
    },
    ...(more ? [{
      key: "section",
      header: "Section",
      cell: (r: Row, i: number) => (
        <Controller control={form.control} name={`lines.${i}.replacement`} render={({ field }) => (
          <Select value={field.value ? "REPLACEMENT" : "SALE"} onValueChange={(v) => field.onChange(v === "REPLACEMENT")} options={SECTIONS} aria-label={`Section, line ${i + 1}, ${nameOf(r)}`} className="h-8 min-w-28 text-[13px]" />
        )} />
      ),
    }] : []),
    { key: "qty", header: "Qty", numeric: true, cell: cell("qty", "Quantity", "w-20") },
    {
      key: "free",
      header: "Free",
      numeric: true,
      cell: (r, i) => {
        const offered = of(i)?.schemeFreeQty;
        const typed = form.watch(`lines.${i}.freeQty`);
        return (
          <>
            {cell("freeQty", "Free quantity", "w-16")(r, i)}
            {offered && typed !== offered && (
              <Button type="button" variant="ghost" size="sm" tabIndex={-1} className="mt-0.5 ml-auto h-6 px-1.5 font-sans text-[12px]" onClick={() => form.setValue(`lines.${i}.freeQty`, offered, { shouldDirty: true, shouldValidate: true })} data-testid="wi-scheme">
                Scheme: {offered} free
              </Button>
            )}
          </>
        );
      },
    },
    { key: "mrp", header: "MRP", numeric: true, cell: (r) => formatMoney(picked[r.batchId]?.mrp) },
    { key: "rate", header: "Rate", numeric: true, cell: (_, i) => <span data-testid="wi-rate">{of(i)?.rate ? formatMoney(of(i)?.rate) : "—"}</span> },
    { key: "disc", header: "Disc %", numeric: true, cell: cell("discountPct", "Discount %", "w-16", usual.discountPct) },
    ...(more ? [
      { key: "cash", header: "Cash %", numeric: true, cell: cell("cashDiscountPct", "Cash discount %", "w-16", usual.cashDiscountPct) },
      { key: "special", header: "Spl %", numeric: true, cell: cell("specialDiscountPct", "Special discount %", "w-16", usual.specialDiscountPct) },
    ] : []),
    { key: "gst", header: "GST", numeric: true, cell: (_, i) => <span className="whitespace-nowrap text-ink-3">{of(i)?.gstRate ? `${of(i)?.gstRate}% ${tax}` : "—"}</span> },
    {
      key: "amount",
      header: "Amount",
      numeric: true,
      cell: (_, i) => (
        <span className="whitespace-nowrap">
          <span className="block font-medium" data-testid="wi-amount">{formatMoney(of(i)?.total ?? "0")}</span>
          <span className="block text-[12px] text-ink-3">{formatMoney(of(i)?.taxable ?? "0")} + {formatMoney(of(i)?.tax ?? "0")}</span>
        </span>
      ),
    },
  ];
  return <LinesTable label="Invoice lines" data-testid="wi-lines" rowTestId="sales-line" rows={rows} getKey={(r) => r.id} onRemove={onRemove} removeLabel={(r) => `Remove ${nameOf(r)}`} onDone={onDone} columns={columns} />;
}
