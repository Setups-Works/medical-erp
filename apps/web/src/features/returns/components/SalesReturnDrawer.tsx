"use client";

import Link from "next/link";
import { d, fixed } from "@marunthagam/billing-engine";
import { Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import { useSalesReturn } from "../salesReturnQueries";
import { NO_BILL, customerLabel, plainNumber, restockLabel, salesReturnErrorMessage, salesReturnHref } from "../salesReturnUtils";
import { returnStatus } from "../utils";

/**
 * Read-only look at one sales return in the side drawer: the customer and branch, the date and reason, the invoice it goes
 * against (plain text: there is no invoice page yet), every line (medicine, batch, quantity, rate, GST, total and whether it
 * goes back to stock) and the totals. Fetched only while open. A draft is changed and posted on its details page.
 */
export function SalesReturnDrawer({ id, onClose }: { id: string | null; onClose: () => void }) {
  const ret = useSalesReturn(id);
  const r = ret.data;
  const status = returnStatus(r?.status);
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={r?.returnNo ? `Sales return ${r.returnNo}` : "Sales return"} description={r ? customerLabel(r.customerName) : undefined}>
      {ret.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void ret.refetch()}>
              Try again
            </Button>
          }
        >
          {salesReturnErrorMessage(ret.error, "Couldn't open this return.")}
        </Callout>
      ) : !r ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="sr-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <StatusText tint={status.tint}>{status.label}</StatusText>
            <Link href={salesReturnHref(r.id ?? "")} className="ml-auto text-[13px] text-ink underline" data-testid="sr-drawer-full">
              Open full page
            </Link>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Customer" value={customerLabel(r.customerName)} />
            <Row label="Branch" value={r.branchName} />
            <Row label="Return date" value={formatDate(r.returnDate)} />
            <Row label="Reason" value={r.reasonLabel} />
            <Row label="Against invoice" value={r.invoice ? [r.invoice.docNo, r.invoice.docDate ? formatDate(r.invoice.docDate) : null].filter(Boolean).join(" · ") : r.noBill ? NO_BILL : "None"} />
            {r.postedAt && <Row label="Posted" value={formatDate(r.postedAt)} />}
            {r.cancelledAt && <Row label="Cancelled" value={formatDate(r.cancelledAt)} />}
            {r.cancelReason && <Row label="Cancel reason" value={r.cancelReason} />}
            {r.notes && <Row label="Notes" value={r.notes} />}
          </dl>
          <Table aria-label="Return lines" data-testid="sr-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th>Batch</Th>
                <Th numeric>Qty</Th>
                <Th numeric>Rate</Th>
                <Th numeric>GST %</Th>
                <Th numeric>Total</Th>
                <Th>Stock</Th>
              </tr>
            </THead>
            <TBody>
              {(r.lines ?? []).map((l) => (
                <Tr key={l.lineNo}>
                  <Td>{l.itemName}</Td>
                  <Td>{l.batchNo ? <span className="font-mono text-[12.5px]">{l.batchNo}</span> : <span className="text-ink-4">—</span>}</Td>
                  <Td numeric>{plainNumber(l.qty)}</Td>
                  <Td numeric>{formatMoney(l.rate)}</Td>
                  <Td numeric>{plainNumber(l.gstRate)}</Td>
                  <Td numeric>{formatMoney(l.lineTotal)}</Td>
                  <Td>{restockLabel(l.restockState)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <dl className="ml-auto grid grid-cols-[auto_auto] gap-x-6 gap-y-1 text-[13.5px]" data-testid="sr-drawer-totals">
            <dt className="text-ink-3">Taxable value</dt>
            <dd className="text-right font-mono tabular-nums">{formatMoney(r.taxableTotal)}</dd>
            <dt className="text-ink-3">GST</dt>
            <dd className="text-right font-mono tabular-nums">{formatMoney(gstTotal(r))}</dd>
            <dt className="text-ink-3">Round off</dt>
            <dd className="text-right font-mono tabular-nums">{formatMoney(r.roundOff)}</dd>
            <dt className="font-medium text-ink">Net</dt>
            <dd className="text-right font-mono font-medium tabular-nums text-ink" data-testid="sr-drawer-net">
              {formatMoney(r.net)}
            </dd>
          </dl>
          <p className="text-[12.5px] text-ink-3">Stock goes back only for lines marked saleable, and only when the return is posted.</p>
          {r.status === "DRAFT" && (
            <Link href={`/sales/returns/detail/?id=${r.id}`} className="self-start text-[13px] text-ink underline">
              Open to edit or post
            </Link>
          )}
        </div>
      )}
    </Sheet>
  );
}

/** CGST + SGST + IGST + cess, added as exact decimals from the 4-decimal text the API sends. */
function gstTotal(r: { cgstTotal?: string; sgstTotal?: string; igstTotal?: string; cessTotal?: string }): string {
  return fixed(d(r.cgstTotal || "0").plus(r.sgstTotal || "0").plus(r.igstTotal || "0").plus(r.cessTotal || "0"), 4);
}

function Row({ label, value }: { label: string; value?: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="min-w-0 break-words text-ink">{value || "—"}</dd>
    </>
  );
}
