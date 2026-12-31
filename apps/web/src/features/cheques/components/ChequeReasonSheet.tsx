"use client";

import { useState } from "react";
import { Button, Callout, Field, Input } from "@marunthagam/ui";
import { chequeReasonForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";

/** Asks why a cheque is cancelled or a leaf voided, then runs the action. The reason is required (1 to 200 characters). */
export function ChequeReasonSheet({ open, title, confirmLabel, onClose, run }: { open: boolean; title: string; confirmLabel: string; onClose: () => void; run: (reason: string) => Promise<unknown> }) {
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const check = chequeReasonForm.safeParse({ reason });
  const submit = async () => {
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Say why.");
    setBusy(true);
    setError(null);
    try {
      await run(reason.trim());
      setReason("");
      onClose();
    } catch (e) {
      setError(problemMessage(e, "Couldn’t save."));
    } finally {
      setBusy(false);
    }
  };
  return (
    <FormSheet open={open} title={title} onClose={onClose}>
      <div className="flex flex-col gap-4" data-testid="cheque-reason-form">
        {error && <Callout tone="critical" data-testid="cheque-reason-error">{error}</Callout>}
        <Field label="Reason" required><Input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} autoFocus data-testid="cheque-reason" /></Field>
        <div className="flex justify-end"><Button onClick={() => void submit()} loading={busy} data-testid="cheque-reason-save">{confirmLabel}</Button></div>
      </div>
    </FormSheet>
  );
}
