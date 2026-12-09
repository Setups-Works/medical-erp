"use client";

import { Badge, Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr } from "@meno/ui";
import { useHeldBill } from "../heldQueries";
import { HELD_NOT_BUILT, RESUME_FALLBACK_REASON, RESUME_LABEL, billName, canDiscardHeld, customerName, exactTime, heldErrorMessage, heldStatus, qtyWithFree, relativeTime, sentAmount, sentDiscount } from "../heldUtils";
import type { HeldBillRef } from "./DiscardHeldBillDialog";

/**
 * One held bill in the side drawer: who held it and when, the customer, the lines exactly as the counter sent them (no
 * totals: prices and tax are worked out when the bill is resumed), "Resume at the counter" (disabled until the POS
 * screen exists, with the API's own reason) and, for people with sales.held.manage, Discard. Fetched only while open.
 */
export function HeldBillDrawer({ id, onClose, canManage, onDiscard }: { id: string | null; onClose: () => void; canManage: boolean; onDiscard: (bill: HeldBillRef) => void }) {
  const bill = useHeldBill(id);
  const b = bill.data;
  const status = heldStatus(b?.status);
  const resume = b?.actions?.find((a) => a.key === "RESUME");

  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={b ? `Suspended bill: ${billName(b.label)}` : "Suspended bill"} description={b ? customerName(b.customerName) : undefined} className="sm:max-w-[840px]">
      {bill.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void bill.refetch()}>
              Try again
            </Button>
          }
        >
          {heldErrorMessage(bill.error, "Couldn't open this bill.")}
        </Callout>
      ) : !b ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="hld-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tint={status.tint}>{status.label}</Badge>
            <span className="ml-auto flex flex-wrap items-center gap-2">
              <Button size="sm" variant="outline" disabled aria-describedby="hld-resume-reason" data-testid="hld-drawer-resume">
                {RESUME_LABEL}
              </Button>
              <span className="text-[12.5px] text-ink-3" data-testid="hld-resume-note">
                Not built yet
              </span>
              {canManage && canDiscardHeld(b.status) && (
                <Button size="sm" variant="outline" onClick={() => onDiscard({ id: b.id ?? "", label: b.label, version: b.version ?? 0 })} data-testid="hld-drawer-discard">
                  Discard bill
                </Button>
              )}
            </span>
          </div>
          <p id="hld-resume-reason" className="text-[12.5px] text-ink-3" data-testid="hld-resume-reason">
            {resume?.reason ?? RESUME_FALLBACK_REASON}
          </p>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Customer" value={customerName(b.customerName)} />
            <Row label="Branch" value={b.branchName} />
            <Row label="Held by" value={b.heldByName} />
            <Row label="Held" value={`${relativeTime(b.heldAt)} · ${exactTime(b.heldAt)}`} />
            {b.discardedAt && <Row label="Discarded" value={`${exactTime(b.discardedAt)}${b.discardedByName ? ` · ${b.discardedByName}` : ""}`} />}
            {b.notes && <Row label="Notes" value={b.notes} />}
          </dl>
          <Table aria-label="Held bill lines" data-testid="hld-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th>Batch</Th>
                <Th numeric>Qty</Th>
                <Th numeric>MRP</Th>
                <Th numeric>Rate</Th>
                <Th numeric>Discount</Th>
              </tr>
            </THead>
            <TBody>
              {(b.lines ?? []).map((l) => (
                <Tr key={l.lineNo}>
                  <Td>{l.itemName}</Td>
                  <Td>{l.batchNo ? <span className="font-mono text-[12.5px]">{l.batchNo}</span> : <span className="text-ink-4">—</span>}</Td>
                  <Td numeric>{qtyWithFree(l.qty, l.freeQty)}</Td>
                  <Td numeric>{sentAmount(l.mrp)}</Td>
                  <Td numeric>{sentAmount(l.rate)}</Td>
                  <Td numeric>{sentDiscount(l.discountPct)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <p className="text-[12.5px] text-ink-3" data-testid="hld-drawer-note">
            Amounts are shown as the counter sent them. Totals are worked out at the counter when the bill is resumed. {HELD_NOT_BUILT}
          </p>
        </div>
      )}
    </Sheet>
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
