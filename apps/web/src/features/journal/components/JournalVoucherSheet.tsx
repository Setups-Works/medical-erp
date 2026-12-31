"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, Field, Input, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@marunthagam/ui";
import { chequeReasonForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useJournalVoucher, useReverseJournal } from "../queries";
import { KIND_LABEL } from "../labels";

/** One manual voucher with its lines (ACX-01); a posted one can be reversed with a reason (a mirror voucher; it is never edited). */
export function JournalVoucherSheet({ id, canManage, onClose }: { id: string | null; canManage: boolean; onClose: () => void }) {
  const q = useJournalVoucher(id);
  const reverse = useReverseJournal();
  const [asking, setAsking] = useState(false);
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const v = q.data?.voucher;
  const submit = () => {
    const check = chequeReasonForm.safeParse({ reason });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Say why.");
    setError(null);
    reverse.mutate({ id: v?.id ?? "", version: v?.version ?? 0, reason: reason.trim() }, { onSuccess: () => { setAsking(false); setReason(""); toast.success("Voucher reversed."); }, onError: (e) => setError(problemMessage(e, "Couldn’t reverse the voucher.")) });
  };
  return (
    <Sheet open={id !== null} onOpenChange={(o) => { if (!o) { setAsking(false); setError(null); onClose(); } }} title={v ? `${KIND_LABEL[v.kind ?? ""] ?? v.kind} voucher ${v.docNo}` : "Voucher"} description={v?.narration}>
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn't open this voucher.")}</Callout> : !v ? <Skeleton className="h-40" /> : (
        <div className="flex flex-col gap-4" data-testid="journal-sheet">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tint={v.status === "POSTED" ? "green" : "slate"}>{v.status === "POSTED" ? "Posted" : "Reversed"}</Badge>
            {canManage && v.status === "POSTED" && !asking && <Button size="sm" variant="outline" className="ml-auto" onClick={() => setAsking(true)} data-testid="journal-reverse">Reverse voucher</Button>}
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <dt className="text-ink-3">Date</dt><dd>{formatDate(v.date ?? "")}</dd>
            <dt className="text-ink-3">Branch</dt><dd>{v.branchName}</dd>
            {v.reference && <><dt className="text-ink-3">Reference</dt><dd>{v.reference}</dd></>}
            {q.data?.reverseReason && <><dt className="text-ink-3">Reversed because</dt><dd className="break-words">{q.data.reverseReason}</dd></>}
          </dl>
          <Table aria-label="Voucher lines" data-testid="journal-lines">
            <THead><tr><Th>Ledger</Th><Th numeric>Debit</Th><Th numeric>Credit</Th></tr></THead>
            <TBody>{(q.data?.lines ?? []).map((l, i) => (<Tr key={i}><Td>{l.ledgerName}</Td><Td numeric>{l.debit ? formatMoney(l.debit) : ""}</Td><Td numeric>{l.credit ? formatMoney(l.credit) : ""}</Td></Tr>))}</TBody>
          </Table>
          {asking && (
            <div className="flex flex-col gap-3 rounded-card border border-hairline p-3" data-testid="journal-reverse-form">
              {error && <Callout tone="critical">{error}</Callout>}
              <Field label="Why is it reversed?" required><Input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} autoFocus data-testid="journal-reverse-reason" /></Field>
              <div className="flex justify-end gap-2"><Button variant="outline" onClick={() => setAsking(false)}>Keep it</Button><Button onClick={submit} loading={reverse.isPending} data-testid="journal-reverse-save">Reverse</Button></div>
            </div>
          )}
        </div>
      )}
    </Sheet>
  );
}
