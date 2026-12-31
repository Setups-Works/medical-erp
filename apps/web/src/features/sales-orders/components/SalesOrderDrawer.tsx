"use client";

import { useRouter } from "next/navigation";
import type { SalesOrderDetail } from "@marunthagam/api-client";
import { Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import { SendTextButton } from "@/components/SendTextButton";
import { problemMessage } from "@/lib/problem";
import { useSalesOrder, useSalesOrderOptions } from "../queries";
import { canCancel, canConfirm, canEdit, editSalesOrderHref, salesOrderStatus } from "../utils";

/**
 * Read-only look at one order in the side drawer: who and where, the dates, the source, the notes, every line with its
 * free quantity, discount and amount, the subtotal, the credit position it was confirmed under, and, for people who can
 * manage orders, Confirm, Change (a draft) and Cancel. Fetched only while open.
 */
export function SalesOrderDrawer({ id, onClose, canManage, onConfirm, onCancel }: { id: string | null; onClose: () => void; canManage: boolean; onConfirm: (o: SalesOrderDetail) => void; onCancel: (o: SalesOrderDetail) => void }) {
  const order = useSalesOrder(id);
  const o = order.data;
  const router = useRouter();
  const options = useSalesOrderOptions(canManage && id !== null);
  const status = salesOrderStatus(o?.status);
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={o?.docNo ? `Sales order ${o.docNo}` : "Sales order"} description={o?.customer?.name}>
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
        <div className="flex flex-col gap-5" data-testid="so-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <StatusText tint={status.tint}>{status.label}</StatusText>
            {o.status === "CONFIRMED" && (
              <SendTextButton
                data-testid="so-drawer-send"
                message={[`Order ${o.docNo} dated ${formatDate(o.docDate)}`, ...(o.lines ?? []).map((l) => `${l.itemName} x ${l.qty}`), `Value before GST: ${formatMoney(o.subtotal)}`].join("\n")}
              />
            )}
            {canManage && (canConfirm(o.status) || canCancel(o.status)) && (
              <span className="ml-auto flex gap-2">
                {canConfirm(o.status) && (
                  <Button size="sm" onClick={() => onConfirm(o)} data-testid="so-drawer-confirm">
                    Confirm
                  </Button>
                )}
                {o.id && canEdit(o, options.data?.sources) && (
                  <Button size="sm" variant="outline" onClick={() => router.push(editSalesOrderHref(o.id ?? ""))} data-testid="so-drawer-edit">
                    Change
                  </Button>
                )}
                {canCancel(o.status) && (
                  <Button size="sm" variant="outline" onClick={() => onCancel(o)} data-testid="so-drawer-cancel">
                    Cancel order
                  </Button>
                )}
              </span>
            )}
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Customer" value={[o.customer?.name, o.customer?.code].filter(Boolean).join(" · ")} />
            <Row label="Branch" value={o.branchName} />
            <Row label="Order date" value={formatDate(o.docDate)} />
            <Row label="Expected by" value={o.expectedDate ? formatDate(o.expectedDate) : "Not set"} />
            <Row label="Came in by" value={o.source} />
            {o.confirmedAt && <Row label="Confirmed" value={formatDate(o.confirmedAt)} />}
            {o.creditExposure && <Row label="Credit checked" value={`${formatMoney(o.creditExposure)} promised${o.creditOverrideUsed ? " (credit override used)" : ""}`} />}
            {o.cancelledAt && <Row label="Cancelled" value={formatDate(o.cancelledAt)} />}
            {o.cancelReason && <Row label="Reason" value={o.cancelReason} />}
            {o.notes && <Row label="Notes" value={o.notes} />}
          </dl>
          <Table aria-label="Order lines" data-testid="so-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th numeric>Qty</Th>
                <Th numeric>Free</Th>
                <Th numeric>Rate</Th>
                <Th numeric>Disc %</Th>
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
                  <Td numeric>{l.freeQty}</Td>
                  <Td numeric>{formatMoney(l.rate)}</Td>
                  <Td numeric>{l.discountPct}</Td>
                  <Td numeric>{formatMoney(l.amount)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <p className="text-right text-[14px] font-medium text-ink">
            Subtotal <span className="ml-2 font-mono tabular-nums" data-testid="so-drawer-subtotal">{formatMoney(o.subtotal)}</span>
          </p>
          <p className="text-[12.5px] text-ink-3">Rates are before GST. The order is not a tax document; the invoice is made at dispatch. Pack and dispatch it from Delivery challans. Only a draft can be changed.</p>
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
