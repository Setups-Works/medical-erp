/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
"use client";

import type { DeliveryChallanDetail } from "@marunthagam/api-client";
import { Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, StatusText } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useChallan } from "../queries";
import { ChallanCasesSection } from "./ChallanCasesSection";
import { canCancelChallan, canDeliver, canDispatch, canInvoiceChallan, canUpdateLr, challanStatus } from "../utils";

type Props = { id: string | null; onClose: () => void; canManage: boolean; onDispatch: (c: DeliveryChallanDetail) => void; onLr: (c: DeliveryChallanDetail) => void; onDeliver: (c: DeliveryChallanDetail) => void; onCancel: (c: DeliveryChallanDetail) => void; /** Given to people who may invoice orders. */ onInvoice?: (c: DeliveryChallanDetail) => void };

/**
 * One challan in the side drawer, which doubles as its packing slip: customer, order, parcels, every medicine with the
 * quantity packed, the transport details and the delivery acknowledgement. "Print" uses the browser's print of this
 * page. People with sales.challan.manage get the actions their status allows. Fetched only while open.
 */
export function ChallanDrawer({ id, onClose, canManage, onDispatch, onLr, onDeliver, onCancel, onInvoice }: Props) {
  const query = useChallan(id);
  const c = query.data;
  const status = challanStatus(c?.status);
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={c?.docNo ? `Challan ${c.docNo}` : "Delivery challan"} description={c?.customer?.name}>
      {query.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void query.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(query.error, "Couldn't open this challan.")}
        </Callout>
      ) : !c ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="dc-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <StatusText tint={status.tint}>{status.label}</StatusText>
            <span className="ml-auto flex flex-wrap gap-2 print:hidden">
              <Button size="sm" variant="outline" onClick={() => window.print()} data-testid="dc-print">
                Print packing slip
              </Button>
              {canManage && canDispatch(c.status) && (
                <Button size="sm" onClick={() => onDispatch(c)} data-testid="dc-drawer-dispatch">
                  Dispatch
                </Button>
              )}
              {canManage && canUpdateLr(c.status) && (
                <Button size="sm" variant="outline" onClick={() => onLr(c)} data-testid="dc-drawer-lr">
                  {c.lrNo ? "Change L.R." : "Add L.R."}
                </Button>
              )}
              {canManage && canDeliver(c.status) && (
                <Button size="sm" onClick={() => onDeliver(c)} data-testid="dc-drawer-deliver">
                  Mark delivered
                </Button>
              )}
              {onInvoice && canInvoiceChallan(c) && (
                <Button size="sm" variant={canDeliver(c.status) ? "outline" : "default"} onClick={() => onInvoice(c)} data-testid="dc-drawer-invoice">
                  Raise invoice
                </Button>
              )}
              {canManage && canCancelChallan(c.status) && (
                <Button size="sm" variant="outline" onClick={() => onCancel(c)} data-testid="dc-drawer-cancel">
                  Cancel challan
                </Button>
              )}
            </span>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Customer" value={[c.customer?.name, c.customer?.code].filter(Boolean).join(" · ")} />
            <Row label="Order" value={c.orderNo} />
            {c.invoiceNo && <Row label="Invoice" value={c.invoiceNo} />}
            <Row label="Branch" value={c.branchName} />
            <Row label="Challan date" value={formatDate(c.docDate)} />
            <Row label="Parcels" value={String(c.parcels ?? "")} />
            {(c.checkers ?? []).length > 0 && <Row label="Checked by" value={(c.checkers ?? []).join(", ")} />}
            {c.notes && <Row label="Notes" value={c.notes} />}
            {c.dispatchedAt && <Row label="Dispatched" value={formatDate(c.dispatchedAt)} />}
            {c.dispatchedAt && <Row label="Transporter" value={c.transporterName ?? "Own delivery"} />}
            {c.vehicleNo && <Row label="Vehicle" value={c.vehicleNo} />}
            {c.dispatchedAt && <Row label="L.R. number" value={c.lrNo ? `${c.lrNo}${c.lrDate ? ` · ${formatDate(c.lrDate)}` : ""}` : "Not added yet"} />}
            {c.deliveredAt && <Row label="Delivered" value={formatDate(c.deliveredAt)} />}
            {c.receivedBy && <Row label="Received by" value={c.receivedBy} />}
            {c.cancelledAt && <Row label="Cancelled" value={formatDate(c.cancelledAt)} />}
            {c.cancelReason && <Row label="Reason" value={c.cancelReason} />}
          </dl>
          <Table aria-label="Challan lines" data-testid="dc-drawer-lines">
            <THead>
              <tr>
                <Th translate="no">Medicine</Th>
                <Th translate="no" numeric>Qty</Th>
                <Th translate="no" numeric>Free</Th>
              </tr>
            </THead>
            <TBody>
              {(c.lines ?? []).map((l) => (
                <Tr key={l.lineNo}>
                  <Td>
                    {l.itemName}
                    {l.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{l.itemCode}</span>}
                  </Td>
                  <Td numeric>{l.qty}</Td>
                  <Td numeric>{l.freeQty}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <ChallanCasesSection challan={c} canManage={canManage} />
          <p className="text-[12.5px] text-ink-3 print:hidden">A challan is not a tax document and moves no stock; the invoice raised for these goods does.</p>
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
