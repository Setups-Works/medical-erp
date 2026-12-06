"use client";

import { d, fixed } from "@meno/billing-engine";
import { Badge, Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@meno/ui";
import { problemMessage } from "@/lib/problem";
import { useReturn } from "../queries";
import { returnStatus } from "../utils";

/**
 * Read-only look at one purchase return in the side drawer: the supplier and branch, the date and reason, the invoice it
 * goes against, every line (medicine, batch, expiry, quantity, rate, GST, total) and the totals. Fetched only while open.
 * A return can't be edited here: posting and cancelling are the Purchase return page (not built yet).
 */
export function ReturnDrawer({ id, onClose }: { id: string | null; onClose: () => void }) {
  const ret = useReturn(id);
  const r = ret.data;
  const status = returnStatus(r?.status);
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={r?.docNo ? `Purchase return ${r.docNo}` : "Purchase return"} description={r?.supplier?.name}>
      {ret.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void ret.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(ret.error, "Couldn't open this return.")}
        </Callout>
      ) : !r ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="ret-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tint={status.tint}>{status.label}</Badge>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Supplier" value={[r.supplier?.name, r.supplier?.code].filter(Boolean).join(" · ")} />
            <Row label="Branch" value={r.branchName} />
            <Row label="Return date" value={formatDate(r.docDate)} />
            <Row label="Reason" value={r.reasonLabel} />
            <Row label="Against invoice" value={r.invoice ? [r.invoice.docNo, r.invoice.supplierInvoiceNo ? `supplier bill ${r.invoice.supplierInvoiceNo}` : null].filter(Boolean).join(" · ") : "None"} />
            {r.postedAt && <Row label="Posted" value={formatDate(r.postedAt)} />}
            {r.cancelledAt && <Row label="Cancelled" value={formatDate(r.cancelledAt)} />}
            {r.cancelReason && <Row label="Cancel reason" value={r.cancelReason} />}
            {r.notes && <Row label="Notes" value={r.notes} />}
          </dl>
          <Table aria-label="Return lines" data-testid="ret-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th>Batch</Th>
                <Th numeric>Qty</Th>
                <Th numeric>Rate</Th>
                <Th numeric>GST %</Th>
                <Th numeric>Total</Th>
              </tr>
            </THead>
            <TBody>
              {(r.lines ?? []).map((l) => (
                <Tr key={l.lineNo}>
                  <Td>
                    {l.itemName}
                    {l.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{l.itemCode}</span>}
                  </Td>
                  <Td>
                    <span className="font-mono text-[12.5px]">{l.batchNo}</span>
                    {l.expiryDate && <span className="ml-2 text-[12px] text-ink-3">exp {formatDate(l.expiryDate)}</span>}
                  </Td>
                  <Td numeric>{l.qty}</Td>
                  <Td numeric>{formatMoney(l.rate)}</Td>
                  <Td numeric>{trimRate(l.gstRate)}</Td>
                  <Td numeric>{formatMoney(l.lineTotal)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <dl className="ml-auto grid grid-cols-[auto_auto] gap-x-6 gap-y-1 text-[13.5px]" data-testid="ret-drawer-totals">
            <dt className="text-ink-3">Taxable value</dt>
            <dd className="text-right font-mono tabular-nums">{formatMoney(r.taxableTotal)}</dd>
            <dt className="text-ink-3">GST</dt>
            <dd className="text-right font-mono tabular-nums">{formatMoney(gstTotal(r))}</dd>
            <dt className="font-medium text-ink">Total</dt>
            <dd className="text-right font-mono font-medium tabular-nums text-ink" data-testid="ret-drawer-total">{formatMoney(r.grandTotal)}</dd>
          </dl>
          <p className="text-[12.5px] text-ink-3">Rates and GST are the ones on the original purchase. Posting and cancelling a return, and its debit note, are not built yet.</p>
        </div>
      )}
    </Sheet>
  );
}

/** CGST + SGST + IGST + cess, added as exact decimals from the 4-decimal text the API sends. */
function gstTotal(r: { cgstTotal?: string; sgstTotal?: string; igstTotal?: string; cessTotal?: string }): string {
  return fixed(d(r.cgstTotal || "0").plus(r.sgstTotal || "0").plus(r.igstTotal || "0").plus(r.cessTotal || "0"), 4);
}

/** "12.0000" → "12", "2.5000" → "2.5". */
function trimRate(v?: string): string {
  return v ? d(v).toString() : "";
}

function Row({ label, value }: { label: string; value?: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="min-w-0 break-words text-ink">{value || "—"}</dd>
    </>
  );
}
