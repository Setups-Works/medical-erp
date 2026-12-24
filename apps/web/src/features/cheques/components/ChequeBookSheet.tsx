"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { ChequeLeaf } from "@marunthagam/api-client";
import { Badge, Button, Callout, DatePicker, Field, Input, Sheet, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { chequeIssueForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useChequeBook, useCloseChequeBook, useIssueCheque, useVoidChequeLeaf } from "../queries";
import { ChequePrintSheet } from "./ChequePrintSheet";
import { ChequeReasonSheet } from "./ChequeReasonSheet";
import { CHEQUE_STATUS } from "./ChequeRegisterTab";

/** One cheque book (ACC-16): every leaf with its state, "Write a cheque" on the next unused leaf, print an issued one, void a spoiled leaf, close the book. */
export function ChequeBookSheet({ id, canManage, onClose }: { id: string | null; canManage: boolean; onClose: () => void }) {
  const q = useChequeBook(id);
  const d = q.data;
  const close = useCloseChequeBook();
  const voidLeaf = useVoidChequeLeaf();
  const [writing, setWriting] = useState<string | null>(null);
  const [voiding, setVoiding] = useState<ChequeLeaf | null>(null);
  const [printId, setPrintId] = useState<string | null>(null);
  const b = d?.book;
  const open = b?.status === "ACTIVE";
  return (
    <>
      <Sheet open={id !== null} onOpenChange={(o) => !o && onClose()} title={b ? `Cheque book ${b.fromNo} to ${b.toNo}` : "Cheque book"} description={b ? `${b.bankName} ···· ${b.accountLast4} · ${b.formatName}` : undefined}>
        {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn't open this book.")}</Callout> : !d || !b ? <Skeleton className="h-40" /> : (
          <div className="flex flex-col gap-3" data-testid="book-sheet">
            <div className="flex flex-wrap gap-2">
              {canManage && open && b.nextLeaf && <Button size="sm" onClick={() => setWriting(b.id ?? null)} data-testid="leaf-write">Write a cheque ({b.nextLeaf})</Button>}
              {canManage && open && <Button size="sm" variant="outline" onClick={() => close.mutate({ id: b.id ?? "", version: b.version ?? 0 }, { onSuccess: () => toast.success("Book closed."), onError: (e) => toast.error(problemMessage(e, "Couldn’t close the book.")) })} data-testid="book-close">Close book</Button>}
              {b.status === "CLOSED" && <Badge tint="slate">Closed</Badge>}
            </div>
            <ul className="flex flex-col divide-y divide-line" data-testid="leaf-list">
              {(d.leaves ?? []).map((l) => (
                <li key={l.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-1.5" data-testid="leaf-row">
                  <span className="w-20 font-mono text-[13px] text-ink">{l.number}</span>
                  <Badge tint={CHEQUE_STATUS[l.status ?? ""]?.tint ?? "slate"}>{CHEQUE_STATUS[l.status ?? ""]?.label ?? l.status}</Badge>
                  <span className="min-w-0 flex-1 basis-40 truncate text-[12.5px] text-ink-2">{l.payee ? `${l.payee} · ${formatMoney(l.amount)} · ${formatDate(l.chequeDate ?? "")}` : l.reason ?? ""}</span>
                  {(l.status === "ISSUED" || l.status === "CLEARED") && <Button size="sm" variant="ghost" onClick={() => setPrintId(l.id ?? null)}>Print</Button>}
                  {canManage && l.status === "UNUSED" && <Button size="sm" variant="ghost" onClick={() => setVoiding(l)} data-testid="leaf-void">Void</Button>}
                </li>
              ))}
            </ul>
          </div>
        )}
      </Sheet>
      <FormSheet open={writing !== null} title={`Write cheque ${b?.nextLeaf ?? ""}`} onClose={() => setWriting(null)}>{writing && b && <IssueForm bookId={b.id ?? ""} onDone={() => setWriting(null)} />}</FormSheet>
      <ChequePrintSheet id={printId} onClose={() => setPrintId(null)} />
      <ChequeReasonSheet open={voiding !== null} title={`Void leaf ${voiding?.number ?? ""}`} confirmLabel="Void leaf" onClose={() => setVoiding(null)}
        run={(reason) => voidLeaf.mutateAsync({ id: voiding?.id ?? "", version: voiding?.version ?? 0, reason }).then(() => toast.success("Leaf voided."))} />
    </>
  );
}

function IssueForm({ bookId, onDone }: { bookId: string; onDone: () => void }) {
  const issue = useIssueCheque();
  const today = new Date().toISOString().slice(0, 10);
  const [payee, setPayee] = useState("");
  const [amount, setAmount] = useState("");
  const [chequeDate, setDate] = useState(today);
  const [memo, setMemo] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  // One key per form, so a double click or a retry after a network error never writes two cheques.
  const [key] = useState(() => crypto.randomUUID());
  const submit = () => {
    const check = chequeIssueForm.safeParse({ payee, amount, chequeDate, memo });
    if (!check.success) return setErrors(Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message])));
    setErrors({});
    setError(null);
    issue.mutate({ bookId, idempotencyKey: key, body: { payee: payee.trim(), amount: amount.trim(), chequeDate, memo: memo.trim() || undefined } }, { onSuccess: () => { toast.success("Cheque written."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t write the cheque.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="issue-form">
      {error && <Callout tone="critical" data-testid="issue-error">{error}</Callout>}
      <Field label="Payee" error={errors.payee} required><Input value={payee} onChange={(e) => setPayee(e.target.value)} maxLength={100} autoFocus data-testid="issue-payee" /></Field>
      <Field label="Amount" error={errors.amount} required><Input inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} data-testid="issue-amount" /></Field>
      <Field label="Cheque date" error={errors.chequeDate} required><DatePicker value={chequeDate} onChange={setDate} min={today} /></Field>
      <Field label="Note" optional error={errors.memo}><Input value={memo} onChange={(e) => setMemo(e.target.value)} maxLength={200} /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={issue.isPending} data-testid="issue-save">Write cheque</Button></div>
    </div>
  );
}
