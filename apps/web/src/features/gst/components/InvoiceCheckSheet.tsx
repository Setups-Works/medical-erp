"use client";

import type { LineCheck } from "@marunthagam/api-client";
import { Badge, Callout, DataTable, Sheet, Skeleton, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useInvoiceCheck } from "../queries";
import { outcomeBadge, rateDiffers, statusBadge, supplyLabel } from "../validationUtils";

const LINE_COLUMNS: TableColumn<LineCheck>[] = [
  { key: "no", header: "#", numeric: true, cell: (l) => l.lineNo },
  { key: "item", header: "Medicine", cell: (l) => l.itemName },
  { key: "hsn", header: "HSN", cell: (l) => (l.hsn ? <span className="font-mono">{l.hsn}</span> : <Badge tint="red">None</Badge>) },
  {
    key: "rate",
    header: "GST %",
    numeric: true,
    cell: (l) => (
      <span className="flex flex-col items-end">
        <span className={rateDiffers(l.gstRate, l.expectedRate) ? "text-critical" : undefined}>{l.gstRate}</span>
        {l.expectedRate ? (
          rateDiffers(l.gstRate, l.expectedRate) && <span className="text-[12px] text-ink-3">HSN {l.rateHsn}: {l.expectedRate}</span>
        ) : (
          l.hsn && <span className="text-[12px] text-ink-3">No rate</span>
        )}
      </span>
    ),
  },
  { key: "taxable", header: "Taxable", numeric: true, cell: (l) => formatMoney(l.taxable) },
  { key: "cgst", header: "CGST", numeric: true, cell: (l) => formatMoney(l.cgst) },
  { key: "sgst", header: "SGST", numeric: true, cell: (l) => formatMoney(l.sgst) },
  { key: "igst", header: "IGST", numeric: true, cell: (l) => formatMoney(l.igst) },
];

function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex flex-col">
      <span className="text-[12px] text-ink-3">{label}</span>
      <span className="font-mono text-[13.5px] text-ink tabular-nums">{value}</span>
    </div>
  );
}

/**
 * One purchase invoice's GST check (GST-11): every issue, the header amounts and each line with the rate the HSN
 * masters give on the supplier's invoice date. Read-only: fixing happens on the invoice or in the masters.
 */
export function InvoiceCheckSheet({ id, onClose }: { id: string | null; onClose: () => void }) {
  const check = useInvoiceCheck(id);
  const d = check.data;
  const inv = d?.invoice;
  const outcome = inv ? outcomeBadge(inv) : null;
  const status = statusBadge(inv?.status);
  return (
    <Sheet open={Boolean(id)} onOpenChange={(open) => !open && onClose()} title={inv ? `Invoice ${inv.docNo}` : "Invoice check"} description={inv ? `${inv.supplierName} · bill ${inv.supplierInvoiceNo} of ${formatDate(inv.supplierInvoiceDate)}` : undefined} className="sm:max-w-[760px]">
      {check.isPending ? (
        <Skeleton className="h-40" />
      ) : check.isError || !d || !inv ? (
        <Callout tone="critical">{problemMessage(check.error, "Couldn't load this invoice's check.")}</Callout>
      ) : (
        <div className="flex flex-col gap-5" data-testid="invoice-check">
          <div className="flex flex-wrap items-center gap-2">
            {outcome && <Badge tint={outcome.tint}>{outcome.label}</Badge>}
            <Badge tint={status.tint}>{status.label}</Badge>
            <span className="text-[13px] text-ink-3">
              {supplyLabel(inv.supplyType)} · {inv.branchName}
              {inv.supplierGstin && (
                <>
                  {" "}
                  · GSTIN <span className="font-mono">{inv.supplierGstin}</span>
                </>
              )}
            </span>
          </div>

          {(inv.issues?.length ?? 0) > 0 ? (
            <ul className="flex flex-col gap-2" data-testid="invoice-check-issues">
              {inv.issues?.map((i, n) => (
                <li key={`${i.code}-${i.lineNo ?? 0}-${n}`} className="flex items-start gap-2 text-[13.5px]">
                  <Badge tint={i.severity === "ERROR" ? "red" : "amber"}>{i.severity === "ERROR" ? "Error" : "Warning"}</Badge>
                  <span className="text-ink-2">{i.message}</span>
                </li>
              ))}
            </ul>
          ) : (
            <Callout tone="success">No GST problems found on this invoice.</Callout>
          )}

          <div className="grid grid-cols-3 gap-3 sm:grid-cols-6">
            <Figure label="Taxable" value={formatMoney(inv.taxableTotal)} />
            <Figure label="CGST" value={formatMoney(d.cgstTotal)} />
            <Figure label="SGST" value={formatMoney(d.sgstTotal)} />
            <Figure label="IGST" value={formatMoney(d.igstTotal)} />
            <Figure label="Round-off" value={formatMoney(d.roundOff)} />
            <Figure label="Total" value={formatMoney(inv.grandTotal)} />
          </div>

          <DataTable label="Invoice lines" rows={d.lines ?? []} getKey={(l) => String(l.lineNo)} columns={LINE_COLUMNS} emptyTitle="This invoice has no lines." data-testid="invoice-check-lines" />
        </div>
      )}
    </Sheet>
  );
}
