"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Textarea } from "@marunthagam/ui";
import { cancelGoodsReceiptFormFor, type CancelGoodsReceiptForm } from "@marunthagam/validation";
import { useCancelGoodsReceipt } from "../grnQueries";
import { grnErrorMessage, isGrnStale } from "../grnUtils";

export type GrnRef = { id: string; docNo: string; version: number };

/**
 * Cancel a goods received note: a reason is required (1 to `reasonMax` characters, from the API's options). The note
 * stays on record as Cancelled and can't be changed again. Sends the version the person saw; if someone else changed the
 * note first the API says so and the dialog asks to reload.
 */
export function CancelGrnDialog({ note, reasonMax, onClose, onDone }: { note: GrnRef | null; reasonMax: number; onClose: () => void; onDone: (docNo: string) => void }) {
  return (
    <Dialog open={note !== null} onOpenChange={(o) => !o && onClose()}>
      {note && <CancelForm key={note.id} note={note} reasonMax={reasonMax} onClose={onClose} onDone={onDone} />}
    </Dialog>
  );
}

function CancelForm({ note, reasonMax, onClose, onDone }: { note: GrnRef; reasonMax: number; onClose: () => void; onDone: (docNo: string) => void }) {
  const cancel = useCancelGoodsReceipt();
  const schema = useMemo(() => cancelGoodsReceiptFormFor(reasonMax), [reasonMax]);
  const form = useForm<CancelGoodsReceiptForm, unknown, { reason: string }>({ resolver: zodResolver(schema), defaultValues: { reason: "" } });
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const { errors, isSubmitting } = form.formState;
  const reason = form.watch("reason");

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await cancel.mutateAsync({ id: note.id, version: note.version, reason: v.reason });
      onDone(note.docNo);
    } catch (e) {
      if (isApiError(e) && e.code === "PURCHASE_GRN_REASON_INVALID") return form.setError("reason", { type: "server", message: grnErrorMessage(e, "Check the reason.") });
      setStale(isGrnStale(e));
      setFormError(grnErrorMessage(e, "Couldn't cancel the goods received note. Try again."));
    }
  });

  return (
    <DialogContent
      title={`Cancel ${note.docNo}?`}
      description="The note stays on record as Cancelled and can't be changed again. This is kept in the audit trail."
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="grn-cancel-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              Keep the note
            </Button>
            <Button type="submit" form="grn-cancel-form" variant="destructive" loading={isSubmitting} data-testid="grn-cancel-confirm">
              Cancel note
            </Button>
          </>
        )
      }
    >
      <form id="grn-cancel-form" onSubmit={(e) => void onSubmit(e)} noValidate className="flex flex-col gap-3" data-testid="grn-cancel-form">
        {formError && (
          <Callout tone="critical">
            <span data-testid="grn-cancel-error">{formError}</span>
          </Callout>
        )}
        <Field label="Reason" error={errors.reason?.message} hint={`${reason.length} / ${reasonMax}`} required>
          <Textarea rows={3} autoFocus maxLength={reasonMax + 50} {...form.register("reason")} data-testid="grn-cancel-reason" />
        </Field>
      </form>
    </DialogContent>
  );
}
