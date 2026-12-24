"use client";

import { useState } from "react";
import { Badge, Button, Callout, Field, Input, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@marunthagam/ui";
import { chequeReasonForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import type { useCancelRateNote, useRateNote } from "../queries";

type Props = {
  target: { side: string; id: string } | null;
  canManage: boolean;
  onClose: () => void;
  useNote: typeof useRateNote;
  useCancel: typeof useCancelRateNote;
  onCancelled: () => void;
};

/** One rate-difference note with its GST lines (ACC-15); a posted note can be cancelled with a reason (it is never edited). */
export function RateNoteSheet({ target, canManage, onClose, useNote, useCancel, onCancelled }: Props) {
  const q = useNote(target?.side ?? "SALE", target?.id ?? null);
  const cancel = useCancel();
  const [asking, setAsking] = useState(false);
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const n = q.data?.note;
  const submit = () => {
    const check = chequeReasonForm.safeParse({ reason });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Say why.");
    setError(null);
    cancel.mutate({ side: target?.side ?? "SALE", id: n?.id ?? "", version: n?.version ?? 0, reason: reason.trim() }, { onSuccess: () => { setAsking(false); setReason(""); onCancelled(); }, onError: (e) => setError(problemMessage(e, "Couldn’t cancel the note.")) });
  };
  return (
    <Sheet open={target !== null} onOpenChange={(o) => { if (!o) { setAsking(false); setError(null); onClose(); } }} title={n ? `${n.side === "SALE" ? "Credit" : "Debit"} note ${n.docNo}` : "Note"} description={n?.partyName}>
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn't open this note.")}</Callout> : !n ? <Skeleton className="h-40" /> : (
        <div className="flex flex-col gap-4" data-testid="note-sheet">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tint={n.status === "POSTED" ? "green" : "slate"}>{n.status === "POSTED" ? "Posted" : "Cancelled"}</Badge>
            {canManage && n.status === "POSTED" && !asking && <Button size="sm" variant="outline" className="ml-auto" onClick={() => setAsking(true)} data-testid="note-cancel">Cancel note</Button>}
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <dt className="text-ink-3">Date</dt><dd>{formatDate(n.docDate ?? "")}</dd>
            <dt className="text-ink-3">Against invoice</dt><dd className="font-mono">{n.invoiceNo}</dd>
            {n.settleMode && <><dt className="text-ink-3">Settled by</dt><dd>{n.settleMode.replaceAll("_", " ").toLowerCase()}</dd></>}
            <dt className="text-ink-3">Reason</dt><dd className="break-words">{n.notes}</dd>
            {n.cancelReason && <><dt className="text-ink-3">Cancelled because</dt><dd className="break-words">{n.cancelReason}</dd></>}
          </dl>
          <Table aria-label="GST lines" data-testid="note-lines">
            <THead><tr><Th numeric>GST rate</Th><Th numeric>Taxable</Th><Th numeric>CGST</Th><Th numeric>SGST</Th><Th numeric>IGST</Th></tr></THead>
            <TBody>{(q.data?.lines ?? []).map((l, i) => (<Tr key={i}><Td numeric>{l.gstRate}%</Td><Td numeric>{formatMoney(l.taxable)}</Td><Td numeric>{formatMoney(l.cgst)}</Td><Td numeric>{formatMoney(l.sgst)}</Td><Td numeric>{formatMoney(l.igst)}</Td></Tr>))}</TBody>
          </Table>
          <p className="text-right text-[14px] font-medium tabular-nums text-ink" data-testid="note-total">Total {formatMoney(n.grandTotal)}</p>
          {asking && (
            <div className="flex flex-col gap-3 rounded-card border border-hairline p-3" data-testid="note-cancel-form">
              {error && <Callout tone="critical">{error}</Callout>}
              <Field label="Why is it cancelled?" required><Input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} autoFocus data-testid="note-cancel-reason" /></Field>
              <div className="flex justify-end gap-2"><Button variant="outline" onClick={() => setAsking(false)}>Keep it</Button><Button onClick={submit} loading={cancel.isPending} data-testid="note-cancel-save">Cancel note</Button></div>
            </div>
          )}
        </div>
      )}
    </Sheet>
  );
}
