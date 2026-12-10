"use client";

import { d } from "@meno/billing-engine";
import { Badge, Button, Callout, Sheet, Skeleton, formatDate, formatMoney } from "@meno/ui";
import { useSalesCreditNote } from "../salesCreditNoteQueries";
import { creditNoteActionLabel, salesCreditNoteErrorMessage, settleText } from "../salesCreditNoteUtils";
import { customerLabel } from "../salesReturnUtils";
import { returnStatus } from "../utils";

/** Tax lines of the totals: shown only when non-zero (an intra-state note has CGST and SGST, an inter-state one IGST). */
const TAX_LINES = [
  ["cgstTotal", "CGST"],
  ["sgstTotal", "SGST"],
  ["igstTotal", "IGST"],
  ["cessTotal", "Cess"],
] as const;

/**
 * Read-only look at one credit note in the side drawer: the customer and branch, the date, the sales return and invoice it
 * belongs to (plain text: there are no details pages to link to yet), how the customer is settled, and the totals. Fetched
 * only while open. Settling it (refund, adjust against outstanding, keep for future bills) is not built, so the drawer says so.
 */
export function SalesCreditNoteDrawer({ id, onClose }: { id: string | null; onClose: () => void }) {
  const note = useSalesCreditNote(id);
  const n = note.data;
  const status = returnStatus(n?.status);
  const notBuilt = ["REFUND", "ADJUST_OUTSTANDING", "CARRY_FORWARD"].map((k) => creditNoteActionLabel(k));
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={n?.creditNoteNo ? `Credit note ${n.creditNoteNo}` : "Credit note"} description={n ? customerLabel(n.customerName) : undefined}>
      {note.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void note.refetch()}>
              Try again
            </Button>
          }
        >
          {salesCreditNoteErrorMessage(note.error, "Couldn't open this credit note.")}
        </Callout>
      ) : !n ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="scn-drawer">
          <div>
            <Badge tint={status.tint}>{status.label}</Badge>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Customer" value={customerLabel(n.customerName)} />
            {n.customerGstin && <Row label="Customer GSTIN" value={n.customerGstin} />}
            <Row label="Branch" value={n.branchName} />
            <Row label="Note date" value={formatDate(n.noteDate)} />
            <Row label="Sales return" value={n.salesReturn ? [n.salesReturn.returnNo, n.salesReturn.returnDate ? formatDate(n.salesReturn.returnDate) : null].filter(Boolean).join(" · ") : "None"} />
            <Row label="Against invoice" value={n.invoice ? [n.invoice.docNo, n.invoice.docDate ? formatDate(n.invoice.docDate) : null].filter(Boolean).join(" · ") : "None"} />
            <Row label="Settlement" value={settleText(n.settleLabel)} />
            {n.postedAt && <Row label="Posted" value={formatDate(n.postedAt)} />}
            {n.cancelledAt && <Row label="Cancelled" value={formatDate(n.cancelledAt)} />}
            {n.cancelReason && <Row label="Cancel reason" value={n.cancelReason} />}
            {n.notes && <Row label="Notes" value={n.notes} />}
          </dl>
          <dl className="ml-auto grid grid-cols-[auto_auto] gap-x-6 gap-y-1 text-[13.5px]" data-testid="scn-drawer-totals">
            <Money label="Taxable value" value={n.taxableTotal} />
            {TAX_LINES.filter(([key]) => !d(n[key] || "0").isZero()).map(([key, label]) => (
              <Money key={key} label={label} value={n[key]} />
            ))}
            <Money label="Round off" value={n.roundOff} />
            <dt className="font-medium text-ink">Net</dt>
            <dd className="text-right font-mono font-medium tabular-nums text-ink" data-testid="scn-drawer-net">
              {formatMoney(n.net)}
            </dd>
          </dl>
          <p className="text-[12.5px] text-ink-3" data-testid="scn-drawer-not-built">
            Not built yet: {notBuilt.join(", ").toLowerCase()}, printing and GST. This credit note is read only.
          </p>
        </div>
      )}
    </Sheet>
  );
}

function Money({ label, value }: { label: string; value?: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="text-right font-mono tabular-nums">{formatMoney(value)}</dd>
    </>
  );
}

function Row({ label, value }: { label: string; value?: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="min-w-0 break-words text-ink">{value || "—"}</dd>
    </>
  );
}
