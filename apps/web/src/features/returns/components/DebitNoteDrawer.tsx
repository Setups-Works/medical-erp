"use client";

import Link from "next/link";
import { d, fixed } from "@marunthagam/billing-engine";
import { Button, Callout, Sheet, Skeleton, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useDebitNote } from "../debitNoteQueries";
import { RETURNS_HREF, returnStatus } from "../utils";

/**
 * Read-only look at one supplier debit note: supplier, branch, date, the purchase return it was raised for and the
 * stored totals (never recomputed). Fetched only while open.
 */
export function DebitNoteDrawer({ id, onClose }: { id: string | null; onClose: () => void }) {
  const note = useDebitNote(id);
  const n = note.data;
  const status = returnStatus(n?.status);
  const seesReturns = usePermissions().has("returns.purchase.view");
  const goods = n?.purchaseReturn;
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={n?.docNo ? `Debit note ${n.docNo}` : "Debit note"} description={n?.supplier?.name}>
      {note.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void note.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(note.error, "Couldn't open this debit note.")}
        </Callout>
      ) : !n ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="dn-drawer">
          <div>
            <StatusText tint={status.tint}>{status.label}</StatusText>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Supplier" value={[n.supplier?.name, n.supplier?.code].filter(Boolean).join(" · ")} />
            <Row label="Branch" value={n.branchName} />
            <Row label="Note date" value={formatDate(n.docDate)} />
            <Row label="Purchase return" value={goods ? [goods.docNo, goods.reasonLabel].filter(Boolean).join(" · ") : "None"} />
            {n.postedAt && <Row label="Posted" value={formatDate(n.postedAt)} />}
            {n.cancelledAt && <Row label="Cancelled" value={formatDate(n.cancelledAt)} />}
            {n.cancelReason && <Row label="Cancel reason" value={n.cancelReason} />}
            {n.notes && <Row label="Notes" value={n.notes} />}
          </dl>
          <dl className="ml-auto grid grid-cols-[auto_auto] gap-x-6 gap-y-1 text-[13.5px]">
            <Money label="Taxable value" value={n.taxableTotal} />
            <Money label="GST" value={fixed(d(n.cgstTotal || "0").plus(n.sgstTotal || "0").plus(n.igstTotal || "0").plus(n.cessTotal || "0"), 4)} />
            <Money label="Round off" value={n.roundOff} />
            <dt className="font-medium text-ink">Total</dt>
            <dd className="text-right font-mono font-medium tabular-nums text-ink" data-testid="dn-drawer-total">{formatMoney(n.grandTotal)}</dd>
          </dl>
          {goods && seesReturns && n.supplier?.id && (
            <Link href={`${RETURNS_HREF}?supplier=${n.supplier.id}`} className="text-[13px] underline">
              This supplier&rsquo;s returns
            </Link>
          )}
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
