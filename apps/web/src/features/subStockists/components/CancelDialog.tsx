"use client";

import { useState } from "react";
import { Button, Callout, Dialog, DialogContent, Field, Input } from "@marunthagam/ui";
import { SUB_REASON_MAX } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";

type Props = { title: string; pending: boolean; onClose: () => void; onConfirm: (reason: string) => Promise<unknown> };

/** A posted record is never edited or deleted: it is cancelled, with the reason. */
export function CancelDialog({ title, pending, onClose, onConfirm }: Props) {
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const submit = async () => {
    if (!reason.trim()) return setError("Say why.");
    try {
      await onConfirm(reason.trim());
      onClose();
    } catch (e) {
      setError(problemMessage(e, "Couldn't cancel it."));
    }
  };
  return (
    <Dialog open onOpenChange={(o) => !o && !pending && onClose()}>
      <DialogContent
        title={title}
        description="It stays on record as cancelled. This can't be undone."
        footer={
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={pending}>
              Keep it
            </Button>
            <Button type="button" variant="destructive" onClick={() => void submit()} loading={pending} data-testid="substockist-cancel-confirm">
              Cancel it
            </Button>
          </>
        }
      >
        <div className="flex flex-col gap-3">
          {error && <Callout tone="critical">{error}</Callout>}
          <Field label="Reason" required>
            <Input value={reason} maxLength={SUB_REASON_MAX} onChange={(e) => setReason(e.target.value)} data-testid="substockist-cancel-reason" />
          </Field>
        </div>
      </DialogContent>
    </Dialog>
  );
}
