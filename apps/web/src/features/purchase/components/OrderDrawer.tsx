"use client";

import Link from "next/link";
import { Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import type { PurchaseOrderDetail } from "@marunthagam/api-client";
import { SendTextButton } from "@/components/SendTextButton";
import { problemMessage } from "@/lib/problem";
import { useOrder } from "../queries";
import { canCancel, canEdit, canIssue, editOrderHref, orderHref, orderStatus } from "../utils";

/**
 * Read-only look at one order in the side drawer (the full order page, PUR-13, is linked from here): who and
 * where, the dates, the notes, every line with its amount and the subtotal, and, for people who can manage orders, Issue
 * and Cancel. Fetched only while open.
 */
export function OrderDrawer({ id, onClose, canManage, onIssue, onCancel }: { id: string | null; onClose: () => void; canManage: boolean; onIssue: (o: PurchaseOrderDetail) => void; onCancel: (o: PurchaseOrderDetail) => void }) {
  const order = useOrder(id);
  const o = order.data;
  const status = orderStatus(o?.status);
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={o?.docNo ? `Purchase order ${o.docNo}` : "Purchase order"} description={o?.supplier?.name}>
      {order.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void order.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(order.error, "Couldn't open this order.")}
        </Callout>
      ) : !o ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="po-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <StatusText tint={status.tint}>{status.label}</StatusText>
            {o.id && (
              <Link href={orderHref(o.id)} className="text-[13px] text-ink underline" data-testid="po-drawer-page-link">
                Open the full page
              </Link>
            )}
            {o.status === "ISSUED" && (
              <SendTextButton
                data-testid="po-drawer-send"
                message={[`Purchase order ${o.docNo} dated ${formatDate(o.docDate)}`, ...(o.lines ?? []).map((l) => `${l.itemName} x ${l.qty}`), o.expectedDate ? `Needed by ${formatDate(o.expectedDate)}` : ""].filter(Boolean).join("\n")}
              />
            )}
            {canManage && (canIssue(o.status) || canCancel(o.status)) && (
              <span className="ml-auto flex gap-2">
                {canEdit(o.status) && o.id && (
                  <Link href={editOrderHref(o.id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="po-drawer-edit">
                    Edit
                  </Link>
                )}
                {canIssue(o.status) && (
                  <Button size="sm" onClick={() => onIssue(o)} data-testid="po-drawer-issue">
                    Issue
                  </Button>
                )}
                {canCancel(o.status) && (
                  <Button size="sm" variant="outline" onClick={() => onCancel(o)} data-testid="po-drawer-cancel">
                    Cancel order
                  </Button>
                )}
              </span>
            )}
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Supplier" value={[o.supplier?.name, o.supplier?.code].filter(Boolean).join(" · ")} />
            <Row label="Branch" value={o.branchName} />
            <Row label="Order date" value={formatDate(o.docDate)} />
            <Row label="Expected by" value={o.expectedDate ? formatDate(o.expectedDate) : "Not set"} />
            {o.issuedAt && <Row label="Issued" value={formatDate(o.issuedAt)} />}
            {o.cancelledAt && <Row label="Cancelled" value={formatDate(o.cancelledAt)} />}
            {o.cancelReason && <Row label="Reason" value={o.cancelReason} />}
            {o.notes && <Row label="Notes" value={o.notes} />}
          </dl>
          <Table aria-label="Order lines" data-testid="po-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th numeric>Qty</Th>
                <Th numeric>Rate</Th>
                <Th numeric>Amount</Th>
              </tr>
            </THead>
            <TBody>
              {(o.lines ?? []).map((l) => (
                <Tr key={l.lineNo}>
                  <Td>
                    {l.itemName}
                    {l.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{l.itemCode}</span>}
                  </Td>
                  <Td numeric>{l.qty}</Td>
                  <Td numeric>{formatMoney(l.rate)}</Td>
                  <Td numeric>{formatMoney(l.amount)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <p className="text-right text-[14px] font-medium text-ink">
            Subtotal <span className="ml-2 font-mono tabular-nums" data-testid="po-drawer-subtotal">{formatMoney(o.subtotal)}</span>
          </p>
          <p className="text-[12.5px] text-ink-3">Rates are before GST. Sending by email is not built yet.</p>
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
