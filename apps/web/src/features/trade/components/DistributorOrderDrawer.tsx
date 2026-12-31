"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useDistributorOrder, useSendOrder } from "../queries";
import { tradeStatus, withdrawLabel } from "../utils";
import { WithdrawOrderDialog } from "./WithdrawOrderDialog";

export function DistributorOrderDrawer({ id, canOrder, onClose }: { id: string | null; canOrder: boolean; onClose: () => void }) {
  const order = useDistributorOrder(id);
  const send = useSendOrder();
  const [withdrawing, setWithdrawing] = useState(false);
  const o = order.data;
  const status = tradeStatus(o?.status, o?.waitingFor);
  const withdraw = canOrder ? withdrawLabel(o?.status, o?.purchaseOrderStatus) : null;
  return (
    <Sheet
      open={id !== null}
      onOpenChange={(open) => {
        if (open) return;
        send.reset();
        onClose();
      }}
      title={o?.purchaseOrderNo ? `Order ${o.purchaseOrderNo}` : "Order"}
      description={o?.distributorName}
    >
      {order.isError ? (
        <Callout tone="critical">{problemMessage(order.error, "Couldn't open this order.")}</Callout>
      ) : !o ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="trade-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tint={status.tint}>{status.label}</Badge>
            <span className="ml-auto flex flex-wrap gap-2">
              {canOrder && o.status === "WAITING" && (
                <Button
                  size="sm"
                  loading={send.isPending}
                  onClick={() => send.mutate(o.id ?? "", { onSuccess: (r) => (r.status === "WAITING" ? toast.info("Still waiting. Try again later.") : toast.success(`Sent to ${r.distributorName}.`)) })}
                  data-testid="trade-send-again"
                >
                  Send again
                </Button>
              )}
              {withdraw && (
                <Button size="sm" variant="outline" onClick={() => setWithdrawing(true)} data-testid="trade-withdraw">
                  {withdraw}
                </Button>
              )}
            </span>
          </div>
          {send.isError && <Callout tone="critical">{problemMessage(send.error, "Couldn't send the order.")}</Callout>}
          {o.status === "WAITING" && (
            <Callout tone="warning">
              {o.waitingFor === "APPROVAL"
                ? "The purchase order is above your approval limit. Once it is approved, press Send again."
                : `${o.distributorName} hasn't received this order yet. Press Send again, or call them if it keeps happening.`}
            </Callout>
          )}
          {o.status === "REFUSED" && o.purchaseOrderStatus !== "CANCELLED" && <Callout tone="warning">They refused the order. Your purchase order is still open: cancel it, or order from someone else.</Callout>}
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Ordered" value={o.createdAt ? formatDate(o.createdAt) : ""} />
            <Row label="Their order number" value={o.salesOrderNo ?? "Not received yet"} />
            {o.expectedDate && <Row label="Expected by" value={formatDate(o.expectedDate)} />}
            {o.answeredAt && <Row label={o.status === "ACCEPTED" ? "Confirmed" : "Closed"} value={formatDate(o.answeredAt)} />}
            {o.reason && <Row label="Reason" value={o.reason} />}
            {o.notes && <Row label="Notes" value={o.notes} />}
          </dl>
          <Table aria-label="Order lines">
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
              {(o.lines ?? []).map((l, i) => (
                <Tr key={`${l.itemId}-${i}`}>
                  <Td>
                    {l.itemName}
                    <span className="block text-[12px] text-ink-3">
                      {[l.distributorItemName !== l.itemName && `theirs: ${l.distributorItemName}`, l.distributorCode, l.hsnCode && `HSN ${l.hsnCode}`, l.gstRate && `GST ${l.gstRate}%`].filter(Boolean).join(" · ")}
                    </span>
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
            Total before GST <span className="ml-2 font-mono tabular-nums">{formatMoney(o.total)}</span>
          </p>
          <WithdrawOrderDialog order={withdrawing ? o : null} onClose={() => setWithdrawing(false)} />
        </div>
      )}
    </Sheet>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="min-w-0 break-words text-ink">{value}</dd>
    </>
  );
}
