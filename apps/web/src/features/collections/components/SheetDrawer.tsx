"use client";

import { toast } from "sonner";
import type { CollectionSheetDetail } from "@marunthagam/api-client";
import { Badge, Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useCollectionSheet, useRemoveCollectionBill, useRemoveCollectionEntry } from "../queries";
import { collectionError, sheetStatus } from "../utils";
import type { SheetAction } from "./SheetActionDialog";

type Props = { id: string | null; onClose: () => void; canManage: boolean; onAction: (sheet: CollectionSheetDetail, action: SheetAction) => void };

/**
 * One collection sheet in the side drawer, which doubles as the printed sheet the collector carries: every bill with what
 * was assigned, what came back and what is left, plus the collections noted. People with payment.collection.manage get
 * the actions an open sheet allows. Fetched only while open.
 */
export function SheetDrawer({ id, onClose, canManage, onAction }: Props) {
  const query = useCollectionSheet(id);
  const removeBill = useRemoveCollectionBill();
  const removeEntry = useRemoveCollectionEntry();
  const s = query.data;
  const status = sheetStatus(s?.status);
  const open = s?.status === "OPEN";
  const hasEntries = (s?.entries ?? []).length > 0;

  const run = async (go: () => Promise<unknown>, done: string) => {
    try {
      await go();
      toast.success(done);
    } catch (e) {
      toast.error(collectionError(e, "Couldn't save the change."));
    }
  };

  return (
    <Sheet open={id !== null} onOpenChange={(o) => !o && onClose()} title={s?.docNo ? `Collection sheet ${s.docNo}` : "Collection sheet"} description={s?.salesmanName}>
      {query.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()}>Try again</Button>}>
          {problemMessage(query.error, "Couldn't open this sheet.")}
        </Callout>
      ) : !s ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="col-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tint={status.tint}>{status.label}</Badge>
            <span className="ml-auto flex flex-wrap gap-2 print:hidden">
              <Button size="sm" variant="outline" onClick={() => window.print()} data-testid="col-print">Print sheet</Button>
              {canManage && open && <Button size="sm" variant="outline" onClick={() => onAction(s, { kind: "bills" })} data-testid="col-add-bills">Tag more bills</Button>}
              {canManage && open && <Button size="sm" onClick={() => onAction(s, { kind: "close" })} data-testid="col-close">Close sheet</Button>}
              {canManage && open && !hasEntries && <Button size="sm" variant="outline" onClick={() => onAction(s, { kind: "cancel" })} data-testid="col-cancel">Cancel sheet</Button>}
            </span>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Collector" value={s.salesmanName} />
            <Row label="Branch" value={s.branchName} />
            <Row label="Sheet date" value={formatDate(s.sheetDate)} />
            <Row label="Assigned" value={formatMoney(s.assigned)} />
            <Row label="Collected" value={formatMoney(s.collected)} testId="col-collected" />
            <Row label="Still to collect" value={formatMoney(s.remaining)} testId="col-remaining" />
            {s.notes && <Row label="Notes" value={s.notes} />}
            {s.closedAt && <Row label="Closed" value={formatDate(s.closedAt)} />}
            {s.cancelledAt && <Row label="Cancelled" value={formatDate(s.cancelledAt)} />}
            {s.cancelReason && <Row label="Reason" value={s.cancelReason} />}
          </dl>
          <Table aria-label="Bills on the sheet" data-testid="col-lines">
            <THead>
              <tr>
                <Th>Customer</Th>
                <Th>Bill</Th>
                <Th>Due</Th>
                <Th numeric>Assigned</Th>
                <Th numeric>Collected</Th>
                <Th numeric>Left</Th>
                {canManage && open && <Th className="print:hidden">Actions</Th>}
              </tr>
            </THead>
            <TBody>
              {(s.lines ?? []).map((l) => (
                <Tr key={l.id} data-testid="col-line">
                  <Td>{l.customerName}</Td>
                  <Td className="font-mono text-[12.5px]">{l.invoiceNo}</Td>
                  <Td>{l.dueDate ? formatDate(l.dueDate) : "—"}</Td>
                  <Td numeric>{formatMoney(l.assigned)}</Td>
                  <Td numeric>{formatMoney(l.collected)}</Td>
                  <Td numeric>{formatMoney(l.remaining)}</Td>
                  {canManage && open && (
                    <Td className="print:hidden">
                      <span className="flex gap-1">
                        <Button size="sm" variant="outline" onClick={() => onAction(s, { kind: "entry", lineId: l.id ?? "" })} data-testid="col-note">Note collection</Button>
                        <Button size="sm" variant="ghost" disabled={removeBill.isPending} onClick={() => void run(() => removeBill.mutateAsync({ id: s.id ?? "", version: s.version ?? 0, lineId: l.id ?? "" }), `Bill ${l.invoiceNo} taken off.`)} data-testid="col-remove-bill">Remove</Button>
                      </span>
                    </Td>
                  )}
                </Tr>
              ))}
            </TBody>
          </Table>
          <section className="flex flex-col gap-2">
            <h3 className="text-[13px] font-medium text-ink-2">Collections noted</h3>
            {(s.entries ?? []).length === 0 ? (
              <p className="text-[13px] text-ink-3" data-testid="col-no-entries">Nothing noted yet.</p>
            ) : (
              <Table aria-label="Collections noted" data-testid="col-entries">
                <THead>
                  <tr>
                    <Th>Date</Th>
                    <Th>Bill</Th>
                    <Th>Reference</Th>
                    <Th numeric>Amount</Th>
                    <Th>By</Th>
                    {canManage && open && <Th className="print:hidden">Actions</Th>}
                  </tr>
                </THead>
                <TBody>
                  {(s.entries ?? []).map((e) => (
                    <Tr key={e.id} data-testid="col-entry">
                      <Td>{formatDate(e.collectedOn)}</Td>
                      <Td className="font-mono text-[12.5px]">{e.invoiceNo}</Td>
                      <Td>{e.reference || "—"}</Td>
                      <Td numeric>{formatMoney(e.amount)}</Td>
                      <Td>{e.recordedByName}</Td>
                      {canManage && open && (
                        <Td className="print:hidden">
                          <Button size="sm" variant="ghost" disabled={removeEntry.isPending} onClick={() => void run(() => removeEntry.mutateAsync({ id: s.id ?? "", version: s.version ?? 0, entryId: e.id ?? "" }), "Collection removed.")} data-testid="col-remove-entry">Remove</Button>
                        </Td>
                      )}
                    </Tr>
                  ))}
                </TBody>
              </Table>
            )}
          </section>
        </div>
      )}
    </Sheet>
  );
}

function Row({ label, value, testId }: { label: string; value?: string; testId?: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="min-w-0 break-words text-ink" data-testid={testId}>{value || "—"}</dd>
    </>
  );
}
