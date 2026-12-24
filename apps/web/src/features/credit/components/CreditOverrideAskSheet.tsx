"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CreditListRow } from "@marunthagam/api-client";
import { Button, Callout, Field, Input } from "@marunthagam/ui";
import { creditAskForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useAskCreditOverride } from "../queries";

/** Asks a manager to let ONE bill go above this customer's limit (PLT-19). The request waits in the approval inbox; approving it there grants the override. For people who cannot grant it themselves. */
export function CreditOverrideAskSheet({ row, onClose }: { row: CreditListRow | null; onClose: () => void }) {
  return (
    <FormSheet open={row !== null} title="Ask a manager to override" onClose={onClose}>
      {row && <AskForm row={row} onDone={onClose} />}
    </FormSheet>
  );
}

function AskForm({ row, onDone }: { row: CreditListRow; onDone: () => void }) {
  const ask = useAskCreditOverride();
  const [amount, setAmount] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const submit = () => {
    const found: Record<string, string> = {};
    const check = creditAskForm.safeParse({ amount, note });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    ask.mutate({ id: row.id ?? "", amount: amount.trim(), note: note.trim() }, { onSuccess: () => { toast.success("Asked. A manager will see it under Approvals."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t send the request.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="credit-ask-form">
      {error && <Callout tone="critical" data-testid="credit-ask-error">{error}</Callout>}
      <p className="text-[13px] text-ink-2">{row.name}: one bill above the credit limit, if a manager agrees.</p>
      <Field label="Bill amount" error={errors.amount} required><Input inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} data-testid="credit-ask-amount" /></Field>
      <Field label="Why" error={errors.note} required><Input value={note} onChange={(e) => setNote(e.target.value)} maxLength={100} data-testid="credit-ask-note" /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={ask.isPending} data-testid="credit-ask-send">Ask a manager</Button></div>
    </div>
  );
}
