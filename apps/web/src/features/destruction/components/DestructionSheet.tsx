"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, Field, Input, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate } from "@marunthagam/ui";
import { destructionCancelForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useCancelDestruction, useDestruction } from "../queries";

/** One destruction record (CMP-14): the batches and quantities, method, place, witnesses and the write-off it belongs to; a recorded one can be cancelled with a reason (never edited). */
export function DestructionSheet({ id, canManage, onClose }: { id: string | null; canManage: boolean; onClose: () => void }) {
  const q = useDestruction(id);
  const cancel = useCancelDestruction();
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const d = q.data;
  const close = () => { setCancelling(false); setReason(""); setError(null); onClose(); };
  const submit = () => {
    const check = destructionCancelForm.safeParse({ reason });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Say why.");
    setError(null);
    cancel.mutate({ id: id ?? "", version: d?.version ?? 0, reason: reason.trim() }, { onSuccess: () => { toast.success("Destruction record cancelled."); setCancelling(false); setReason(""); }, onError: (e) => setError(problemMessage(e, "Couldn’t cancel the record.")) });
  };
  return (
    <Sheet open={id !== null} onOpenChange={(o) => !o && close()} title={d?.docNo ?? "Destruction record"} description={d ? `${d.branchName} · write-off ${d.adjustmentNo}` : undefined}>
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t open the record.")}</Callout> : !d ? <Skeleton className="h-40" /> : (
        <div className="flex flex-col gap-4" data-testid="destruction-sheet">
          <div className="flex flex-wrap items-center gap-2 text-[13px] text-ink-2">
            <Badge tint={d.status === "POSTED" ? "green" : "slate"}>{d.status === "POSTED" ? "Recorded" : "Cancelled"}</Badge>
            <span>Destroyed on {formatDate(d.destroyedOn ?? "")}</span><span>· {d.reasonLabel}</span><span>· {d.methodLabel}</span>
          </div>
          <p className="text-[13px] text-ink-2">Place: {d.location}{d.agency ? ` · Agency: ${d.agency}` : ""}</p>
          {d.notes && <p className="text-[13px] text-ink-2">{d.notes}</p>}
          {d.status === "CANCELLED" && <Callout tone="warning" data-testid="destruction-cancelled">Cancelled: {d.cancelReason}</Callout>}
          <Table aria-label="Batches destroyed" data-testid="destruction-lines">
            <THead><tr><Th>Medicine</Th><Th>Batch</Th><Th>Expiry</Th><Th numeric>Quantity</Th></tr></THead>
            <TBody>{(d.lines ?? []).map((l) => (<Tr key={l.id}><Td>{l.itemName}</Td><Td>{l.batchNo}</Td><Td>{l.expiry ? formatDate(l.expiry) : ""}</Td><Td numeric>{l.qty}</Td></Tr>))}</TBody>
          </Table>
          <div className="flex flex-col gap-1" data-testid="destruction-witnesses">
            <span className="text-[12.5px] font-medium text-ink-2">Witnesses</span>
            {(d.witnesses ?? []).map((w, i) => <span key={i} className="text-[13px] text-ink">{w.name}{w.designation ? `, ${w.designation}` : ""}</span>)}
          </div>
          {canManage && d.status === "POSTED" && (cancelling ? (
            <div className="flex flex-col gap-3" data-testid="destruction-cancel-form">
              {error && <Callout tone="critical" data-testid="destruction-cancel-error">{error}</Callout>}
              <Field label="Reason for cancelling" required><Input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} autoFocus data-testid="destruction-cancel-reason" /></Field>
              <div className="flex justify-end gap-2"><Button variant="outline" onClick={() => setCancelling(false)}>Keep it</Button><Button onClick={submit} loading={cancel.isPending} data-testid="destruction-cancel-save">Cancel record</Button></div>
            </div>
          ) : <div className="flex justify-end"><Button variant="outline" onClick={() => setCancelling(true)} data-testid="destruction-cancel">Cancel this record</Button></div>)}
        </div>
      )}
    </Sheet>
  );
}
