"use client";

import { useRouter } from "next/navigation";
import type { GoodsReceiptDetail } from "@marunthagam/api-client";
import { Badge, Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useGoodsReceipt } from "../grnQueries";
import { GRN_STOCK_NOTE, canCancelGrn, canEditGrn, canInvoiceGrn, editGrnHref, grnStatus, invoiceFromGrnHref, showQty } from "../grnUtils";

/**
 * Read-only look at one goods received note in the side drawer: who and where, the challan, the notes, every line with
 * its batch, dates, MRP and quantities (an Expired badge when the batch was already past expiry), the totals and, for
 * people who can manage notes, Edit and Cancel; people who enter purchase invoices can create one from it. Fetched only while open.
 */
export function GrnDrawer({ id, onClose, canManage, canInvoice, onCancel }: { id: string | null; onClose: () => void; canManage: boolean; canInvoice: boolean; onCancel: (n: GoodsReceiptDetail) => void }) {
  const router = useRouter();
  const note = useGoodsReceipt(id);
  const n = note.data;
  const status = grnStatus(n?.status);
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={n?.docNo ? `Goods received note ${n.docNo}` : "Goods received note"} description={n?.supplier?.name} className="sm:max-w-[920px]">
      {note.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void note.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(note.error, "Couldn't open this goods received note.")}
        </Callout>
      ) : !n ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="grn-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <StatusText tint={status.tint}>{status.label}</StatusText>
            <span className="ml-auto flex flex-wrap gap-2">
              {canManage && canEditGrn(n.status) && (
                <Button size="sm" variant="outline" onClick={() => router.push(editGrnHref(n.id ?? ""))} data-testid="grn-drawer-edit">
                  Edit note
                </Button>
              )}
              {canManage && canCancelGrn(n.status) && (
                <Button size="sm" variant="outline" onClick={() => onCancel(n)} data-testid="grn-drawer-cancel">
                  Cancel note
                </Button>
              )}
              {canInvoice && canInvoiceGrn(n.status) && (
                <Button size="sm" onClick={() => router.push(invoiceFromGrnHref(n.id ?? ""))} data-testid="grn-drawer-invoice">
                  Create purchase invoice
                </Button>
              )}
            </span>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Supplier" value={[n.supplier?.name, n.supplier?.code].filter(Boolean).join(" · ")} />
            <Row label="Branch" value={n.branchName} />
            <Row label="Received on" value={formatDate(n.docDate)} />
            {Boolean(n.orders?.length) && <Row label="Purchase orders" value={n.orders?.map((o) => o.docNo).join(", ")} />}
            <Row label="Challan / bill no." value={n.challanNo} />
            <Row label="Challan date" value={n.challanDate ? formatDate(n.challanDate) : undefined} />
            {n.cancelledAt && <Row label="Cancelled" value={formatDate(n.cancelledAt)} />}
            {n.cancelReason && <Row label="Reason" value={n.cancelReason} />}
            {n.notes && <Row label="Notes" value={n.notes} />}
          </dl>
          <Table aria-label="Goods received lines" data-testid="grn-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th>Batch</Th>
                <Th>Mfg</Th>
                <Th>Expiry</Th>
                <Th numeric>MRP</Th>
                <Th numeric>Received</Th>
                <Th numeric>Free</Th>
                <Th numeric>Short</Th>
                <Th numeric>Excess</Th>
                <Th numeric>Damaged</Th>
              </tr>
            </THead>
            <TBody>
              {(n.lines ?? []).map((l) => (
                <Tr key={l.lineNo} data-testid="grn-drawer-line">
                  <Td>
                    {l.itemName}
                    {l.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{l.itemCode}</span>}
                    {l.notes && <span className="mt-0.5 block text-[12.5px] text-ink-3">{l.notes}</span>}
                  </Td>
                  <Td className="font-mono">{l.batchNo}</Td>
                  <Td>{l.mfgDate ? formatDate(l.mfgDate) : "—"}</Td>
                  <Td>
                    {l.expiryDate ? formatDate(l.expiryDate) : "—"}
                    {l.expired && (
                      <span className="ml-2 inline-block" data-testid="grn-drawer-expired">
                        <Badge tint="red">Expired</Badge>
                      </span>
                    )}
                  </Td>
                  <Td numeric>{formatMoney(l.mrp)}</Td>
                  <Td numeric>{showQty(l.receivedQty)}</Td>
                  <Td numeric>{showQty(l.freeQty)}</Td>
                  <Td numeric>{showQty(l.shortQty)}</Td>
                  <Td numeric>{showQty(l.excessQty)}</Td>
                  <Td numeric>{showQty(l.damagedQty)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <p className="text-right text-[14px] font-medium text-ink">
            Received <span className="ml-2 font-mono tabular-nums" data-testid="grn-drawer-received">{showQty(n.receivedQty)}</span>
            <span className="ml-6">
              Damaged <span className="ml-2 font-mono tabular-nums" data-testid="grn-drawer-damaged">{showQty(n.damagedQty)}</span>
            </span>
          </p>
          {canInvoiceGrn(n.status) && <p className="text-[12.5px] text-ink-3">{GRN_STOCK_NOTE}</p>}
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
