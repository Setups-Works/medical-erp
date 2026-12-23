"use client";

import { useState } from "react";
import { toast } from "sonner";
import { d, fixed } from "@meno/billing-engine";
import { Badge, Button, Callout, Field, Textarea, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCancelReturn, usePostReturn, useReturn } from "../queries";
import { returnStatus } from "../utils";

/**
 * Read-only look at one purchase return in the side drawer: the supplier and branch, the date and reason, the invoice it
 * goes against, every line (medicine, batch, expiry, quantity, rate, GST, total) and the totals. Fetched only while open.
 * A return can't be edited. A draft can be posted (stock out and debit note) or cancelled with a reason (returns.purchase.manage).
 * A return that was never posted has no GST: the column is left out and the GST line says so.
 */
export function ReturnDrawer({ id, onClose }: { id: string | null; onClose: () => void }) {
  const ret = useReturn(id);
  const r = ret.data;
  const status = returnStatus(r?.status);
  const canManage = usePermissions().has("returns.purchase.manage");
  const draft = r?.status === "DRAFT";
  // GST exists only on a return that was posted; a draft, cancelled or not, has none.
  const posted = Boolean(r?.postedAt);
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={r?.docNo ? `Purchase return ${r.docNo}` : "Purchase return"} description={r?.supplier?.name}>
      {ret.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void ret.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(ret.error, "Couldn't open this return.")}
        </Callout>
      ) : !r ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="ret-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tint={status.tint}>{status.label}</Badge>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Supplier" value={[r.supplier?.name, r.supplier?.code].filter(Boolean).join(" · ")} />
            <Row label="Branch" value={r.branchName} />
            <Row label="Return date" value={formatDate(r.docDate)} />
            <Row label="Reason" value={r.reasonLabel} />
            <Row label="Against invoice" value={r.invoice ? [r.invoice.docNo, r.invoice.supplierInvoiceNo ? `supplier bill ${r.invoice.supplierInvoiceNo}` : null].filter(Boolean).join(" · ") : "None"} />
            {r.postedAt && <Row label="Posted" value={formatDate(r.postedAt)} />}
            {r.debitNoteNo && <Row label="Debit note" value={r.debitNoteNo} />}
            {r.cancelledAt && <Row label="Cancelled" value={formatDate(r.cancelledAt)} />}
            {r.cancelReason && <Row label="Cancel reason" value={r.cancelReason} />}
            {r.notes && <Row label="Notes" value={r.notes} />}
          </dl>
          <Table aria-label="Return lines" data-testid="ret-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th>Batch</Th>
                <Th numeric>Qty</Th>
                <Th numeric>Rate</Th>
                {posted && <Th numeric>GST %</Th>}
                <Th numeric>Total</Th>
              </tr>
            </THead>
            <TBody>
              {(r.lines ?? []).map((l) => (
                <Tr key={l.lineNo}>
                  <Td>
                    {l.itemName}
                    {l.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{l.itemCode}</span>}
                  </Td>
                  <Td>
                    <span className="font-mono text-[12.5px]">{l.batchNo}</span>
                    {l.expiryDate && <span className="ml-2 text-[12px] text-ink-3">exp {formatDate(l.expiryDate)}</span>}
                  </Td>
                  <Td numeric>{l.qty}</Td>
                  <Td numeric>{formatMoney(l.rate)}</Td>
                  {posted && <Td numeric>{trimRate(l.gstRate)}</Td>}
                  <Td numeric>{formatMoney(l.lineTotal)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <dl className="ml-auto grid grid-cols-[auto_auto] gap-x-6 gap-y-1 text-[13.5px]" data-testid="ret-drawer-totals">
            <dt className="text-ink-3">Taxable value</dt>
            <dd className="text-right font-mono tabular-nums">{formatMoney(r.taxableTotal)}</dd>
            <dt className="text-ink-3">GST</dt>
            <dd className="text-right font-mono tabular-nums">{posted ? formatMoney(gstTotal(r)) : "Not worked out"}</dd>
            <dt className="font-medium text-ink">Total</dt>
            <dd className="text-right font-mono font-medium tabular-nums text-ink" data-testid="ret-drawer-total">{formatMoney(r.grandTotal)}</dd>
          </dl>
          <p className="text-[12.5px] text-ink-3">
            {draft ? "A draft is a record only: no stock has left and there is no debit note. The total is before GST, which posting adds from the purchase invoice." : posted ? "Posted: the stock has left and the debit note is raised. A posted return can't be changed." : "This draft was cancelled. No stock left and there is no debit note."}
          </p>
          {draft && canManage && r.id && <PostDraft key={`post-${r.id}`} id={r.id} version={r.version ?? 0} />}
          {draft && canManage && r.id && <CancelDraft key={r.id} id={r.id} version={r.version ?? 0} docNo={r.docNo ?? ""} />}
        </div>
      )}
    </Sheet>
  );
}

/** Post a draft. The button asks once more, because a posted return can't be changed. */
function PostDraft({ id, version }: { id: string; version: number }) {
  const post = usePostReturn();
  const [asking, setAsking] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [key] = useState(() => crypto.randomUUID());
  const submit = async () => {
    setError(null);
    try {
      const posted = await post.mutateAsync({ id, version, idempotencyKey: key });
      toast.success(`Return posted. Debit note ${posted.debitNoteNo ?? ""} raised.`);
    } catch (e) {
      setAsking(false);
      setError(problemMessage(e, "Couldn't post the return. Try again."));
    }
  };
  return (
    <div className="flex flex-col items-start gap-2 border-t border-line pt-4" data-testid="ret-post">
      {error && (
        <div role="alert" data-testid="ret-post-error">
          <Callout tone="critical">{error}</Callout>
        </div>
      )}
      {asking ? (
        <>
          <p className="text-[13px] text-ink">The stock leaves your batches and a debit note is raised. This can&rsquo;t be undone.</p>
          <div className="flex gap-2">
            <Button size="sm" onClick={() => void submit()} disabled={post.isPending} data-testid="ret-post-confirm">
              Post now
            </Button>
            <Button size="sm" variant="outline" onClick={() => setAsking(false)} disabled={post.isPending}>
              Not yet
            </Button>
          </div>
        </>
      ) : (
        <Button size="sm" onClick={() => setAsking(true)} data-testid="ret-post-start">
          Post return
        </Button>
      )}
    </div>
  );
}

/** Cancel a draft: a reason is needed; the version seen is sent so a change by someone else is not overwritten. */
function CancelDraft({ id, version, docNo }: { id: string; version: number; docNo: string }) {
  const cancel = useCancelReturn();
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const submit = async () => {
    if (!reason.trim()) return setError("Say why you are cancelling this return.");
    setError(null);
    try {
      await cancel.mutateAsync({ id, version, reason: reason.trim() });
      toast.success(`Return ${docNo} cancelled.`);
    } catch (e) {
      setError(problemMessage(e, "Couldn't cancel the return. Try again."));
    }
  };
  return (
    <div className="flex flex-col items-start gap-2 border-t border-line pt-4" data-testid="ret-cancel">
      <Field label="Why cancel this draft?" error={error ?? undefined} className="w-full" required>
        <Textarea rows={2} maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="ret-cancel-reason" />
      </Field>
      <Button variant="outline" size="sm" onClick={() => void submit()} disabled={cancel.isPending} data-testid="ret-cancel-submit">
        Cancel draft
      </Button>
    </div>
  );
}

/** CGST + SGST + IGST + cess, added as exact decimals from the 4-decimal text the API sends. */
function gstTotal(r: { cgstTotal?: string; sgstTotal?: string; igstTotal?: string; cessTotal?: string }): string {
  return fixed(d(r.cgstTotal || "0").plus(r.sgstTotal || "0").plus(r.igstTotal || "0").plus(r.cessTotal || "0"), 4);
}

/** "12.0000" → "12", "2.5000" → "2.5". */
function trimRate(v?: string): string {
  return v ? d(v).toString() : "";
}

function Row({ label, value }: { label: string; value?: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="min-w-0 break-words text-ink">{value || "—"}</dd>
    </>
  );
}
