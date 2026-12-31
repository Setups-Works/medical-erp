"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { isApiError, type PurchaseOrderDetail } from "@marunthagam/api-client";
import { Button, Callout, Card, PageHeader, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import { ORDER_DEFAULT_REASON_MAX } from "@marunthagam/validation";
import { supplierHref } from "@/features/party/utils";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useOrder, useOrderOptions } from "../queries";
import { GRN_HREF } from "../grnUtils";
import { ORDERS_HREF, canCancel, canEdit, canIssue, editOrderHref, formatStamp, orderReceiving, orderStatus, orderTimeline } from "../utils";
import { CancelOrderDialog, type OrderRef } from "./CancelOrderDialog";
import { OrderSendPanel } from "./OrderSendPanel";
import { IssueOrderDialog } from "./IssueOrderDialog";

/**
 * Purchase order details (/purchase/orders/[id], PUR-13 partly), served at /purchase/orders/detail?id= because the static
 * export can't pre-render ids (ADR-0003). Shows the order, its lines and a timeline of what the API records (created,
 * issued, cancelled). With purchase.order.manage: Edit and Issue (draft) and Cancel (draft or issued), with the version the person
 * saw. Receiving shows what goods received notes brought in for each line and whether the order is open, partly or fully received.
 * Needs purchase.order.view; the API checks every call. Esc goes back to the list.
 */
export function OrderDetailsScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const canView = permissions.has("purchase.order.view");
  const canManage = permissions.has("purchase.order.manage");
  const order = useOrder(id || null);
  const options = useOrderOptions(canManage);
  const [issuing, setIssuing] = useState<OrderRef | null>(null);
  const [issueError, setIssueError] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState<OrderRef | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (order.isError && isApiError(order.error) && order.error.status === 403);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(ORDERS_HREF);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router]);

  const o = order.data;
  const status = orderStatus(o?.status);
  const ref = (x: PurchaseOrderDetail): OrderRef => ({ id: x.id ?? "", docNo: x.docNo ?? "", version: x.version ?? 0 });
  const header = (
    <PageHeader
      eyebrow={
        <>
          Purchase /{" "}
          <Link href={ORDERS_HREF} className="hover:text-ink" data-testid="po-back">
            Purchase orders
          </Link>
        </>
      }
      title={
        <span className="inline-flex flex-wrap items-center gap-2">
          <span data-testid="po-title">{o?.docNo ?? "Purchase order"}</span>
          {o && <StatusText tint={status.tint}>{status.label}</StatusText>}
        </span>
      }
      description={o?.supplier?.name ? `Order to ${o.supplier.name}.` : "What was ordered, and where the order stands."}
      actions={
        o && canManage && (canIssue(o.status) || canCancel(o.status)) ? (
          <span className="flex flex-wrap gap-2">
            {canEdit(o.status) && (
              <Button variant="outline" onClick={() => router.push(editOrderHref(o.id ?? ""))} data-testid="po-page-edit">
                Edit
              </Button>
            )}
            {canIssue(o.status) && (
              <Button onClick={() => { setIssueError(null); setIssuing(ref(o)); }} data-testid="po-page-issue">
                Issue
              </Button>
            )}
            {canCancel(o.status) && (
              <Button variant="outline" onClick={() => setCancelling(ref(o))} data-testid="po-page-cancel">
                Cancel order
              </Button>
            )}
          </span>
        ) : undefined
      }
      className="mb-0"
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="po-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see purchase orders. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">
          Pick an order from the <Link href={ORDERS_HREF} className="underline">list</Link> to see its details.
        </Callout>
      </div>
    );
  }
  if (order.isError) {
    const notFound = isApiError(order.error) && (order.error.status === 404 || order.error.status === 400);
    return (
      <div className="flex flex-col gap-4" data-testid={notFound ? "po-not-found" : undefined}>
        {header}
        <Callout
          tone="critical"
          action={
            notFound ? (
              <Link href={ORDERS_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
                Back to purchase orders
              </Link>
            ) : (
              <Button variant="outline" size="sm" onClick={() => void order.refetch()}>
                Try again
              </Button>
            )
          }
        >
          {notFound ? "This purchase order doesn't exist. It may have been removed, or the link is wrong." : problemMessage(order.error, "Couldn't load this purchase order.")}
        </Callout>
      </div>
    );
  }
  if (order.isPending || !o) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-48" />
        <Skeleton className="h-32" />
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6" data-testid="po-details">
      {header}
      {o.status === "ISSUED" && <OrderSendPanel key={o.id} order={o} canManage={canManage} />}
      <div className="grid gap-4 lg:grid-cols-[2fr_1fr]">
        <Summary order={o} />
        <Timeline order={o} />
      </div>
      <Lines order={o} />
      <Receiving order={o} />

      <IssueOrderDialog order={issuing} error={issueError} onError={setIssueError} onClose={() => setIssuing(null)} />
      <CancelOrderDialog
        order={cancelling}
        reasonMax={options.data?.reasonMaxLength ?? ORDER_DEFAULT_REASON_MAX}
        onClose={() => setCancelling(null)}
        onDone={(docNo) => {
          setCancelling(null);
          toast.success(`Purchase order ${docNo} cancelled.`);
        }}
      />
    </div>
  );
}

function Fact({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className="mt-0.5 break-words text-[13.5px] text-ink">{children || <span className="text-ink-4">—</span>}</dd>
    </div>
  );
}

function Summary({ order: o }: { order: PurchaseOrderDetail }) {
  return (
    <Card className="flex flex-col gap-4">
      <h2 className="text-[13.5px] font-medium text-ink">Order</h2>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2" data-testid="po-summary">
        <Fact label="Supplier">
          {o.supplier?.id && (
            <Link href={supplierHref(o.supplier.id)} className="underline" data-testid="po-supplier-link">
              {o.supplier.name}
            </Link>
          )}
          {o.supplier?.code && <span className="ml-2 font-mono text-[12px] text-ink-3">{o.supplier.code}</span>}
        </Fact>
        <Fact label="Branch">{o.branchName}</Fact>
        <Fact label="Order date">{formatDate(o.docDate)}</Fact>
        <Fact label="Expected by">{o.expectedDate ? formatDate(o.expectedDate) : "Not set"}</Fact>
        <Fact label="Subtotal (before GST)">
          <span className="font-mono tabular-nums" data-testid="po-subtotal">{formatMoney(o.subtotal)}</span>
        </Fact>
        {o.cancelReason && <Fact label="Cancel reason">{o.cancelReason}</Fact>}
        {o.notes && (
          <div className="min-w-0 sm:col-span-2">
            <dt className="text-[12px] text-ink-3">Notes</dt>
            <dd className="mt-0.5 break-words whitespace-pre-wrap text-[13.5px] text-ink">{o.notes}</dd>
          </div>
        )}
      </dl>
    </Card>
  );
}

function Timeline({ order }: { order: PurchaseOrderDetail }) {
  const steps = orderTimeline(order);
  return (
    <Card className="flex flex-col gap-4">
      <h2 className="text-[13.5px] font-medium text-ink">Timeline</h2>
      <ol className="flex flex-col gap-3" data-testid="po-timeline">
        {steps.map((s) => (
          <li key={s.key} className="flex items-baseline justify-between gap-3 text-[13.5px]" data-testid={`po-step-${s.key}`}>
            <span className="text-ink">{s.label}</span>
            <span className="font-mono text-[12.5px] text-ink-3">{formatStamp(s.at)}</span>
          </li>
        ))}
      </ol>
    </Card>
  );
}

function Lines({ order: o }: { order: PurchaseOrderDetail }) {
  const wide = useMediaQuery("(min-width: 768px)");
  const lines = o.lines ?? [];
  return (
    <section className="flex flex-col gap-3" aria-labelledby="po-lines-title">
      <h2 id="po-lines-title" className="text-[13.5px] font-medium text-ink">Medicines ({lines.length})</h2>
      {wide ? (
        <Table aria-label="Order lines" data-testid="po-lines">
          <THead>
            <tr>
              <Th numeric>No.</Th>
              <Th>Medicine</Th>
              <Th numeric>Qty</Th>
              <Th numeric>Received</Th>
              <Th numeric>Rate</Th>
              <Th numeric>Amount</Th>
            </tr>
          </THead>
          <TBody>
            {lines.map((l) => (
              <Tr key={l.lineNo} data-testid="po-line">
                <Td numeric>{l.lineNo}</Td>
                <Td>
                  {l.itemName}
                  {l.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{l.itemCode}</span>}
                </Td>
                <Td numeric>{l.qty}</Td>
                <Td numeric>{l.receivedQty}</Td>
                <Td numeric>{formatMoney(l.rate)}</Td>
                <Td numeric>{formatMoney(l.amount)}</Td>
              </Tr>
            ))}
          </TBody>
        </Table>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="po-lines">
          {lines.map((l) => (
            <li key={l.lineNo} className="flex flex-col gap-1 px-4 py-3" data-testid="po-line">
              <span className="text-[13.5px] text-ink">
                {l.lineNo}. {l.itemName}
                {l.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{l.itemCode}</span>}
              </span>
              <span className="flex items-baseline justify-between gap-3 text-[12.5px] text-ink-3">
                <span className="font-mono tabular-nums">{l.qty} x {formatMoney(l.rate)} · {l.receivedQty} received</span>
                <span className="font-mono text-[13px] text-ink tabular-nums">{formatMoney(l.amount)}</span>
              </span>
            </li>
          ))}
        </ul>
      )}
      <p className="text-right text-[14px] font-medium text-ink">
        Subtotal <span className="ml-2 font-mono tabular-nums">{formatMoney(o.subtotal)}</span>
      </p>
    </section>
  );
}

/** What goods received notes brought in against this order (PUR-13); cancelled notes don't count. */
function Receiving({ order }: { order: PurchaseOrderDetail }) {
  const receiving = orderReceiving(order);
  return (
    <Card className="flex flex-col gap-2" data-testid="po-receiving">
      <h2 className="text-[13.5px] font-medium text-ink">Receiving</h2>
      <StatusText tint={receiving.tint}>{receiving.label}</StatusText>
      <p className="text-[13.5px] text-ink-3">{receiving.note}</p>
      {order.status === "ISSUED" && (
        <p className="text-[13.5px] text-ink-3">
          Record what arrives as a <Link href={GRN_HREF} className="underline underline-offset-2 hover:text-ink">goods received note</Link>. Everything still to come is under <Link href="/purchase/pending/" className="underline underline-offset-2 hover:text-ink">Pending lines</Link>.
        </p>
      )}
    </Card>
  );
}
