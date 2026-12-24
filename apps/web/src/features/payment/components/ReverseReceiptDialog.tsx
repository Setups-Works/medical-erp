"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogClose, DialogContent, Field, Textarea, formatMoney } from "@marunthagam/ui";
import { RECEIPT_REASON_MAX, reverseReceiptForm, type ReverseReceiptValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useReverseReceipt } from "../receiptQueries";
import { receiptProblem } from "../receiptUtils";

/** Reverse a receipt: a reason is required and the dialog says plainly that it can't be undone. Esc closes. */
export function ReverseReceiptDialog({ id, version, docNo, amount, onClose, onFailed }: { id: string; version: number; docNo: string; amount: string; onClose: () => void; onFailed: (message: string) => void }) {
  const reverse = useReverseReceipt();
  const form = useForm<ReverseReceiptValues>({ resolver: zodResolver(reverseReceiptForm), defaultValues: { reason: "" } });
  const { errors, isSubmitting } = form.formState;
  const length = form.watch("reason").length;

  const onSubmit = form.handleSubmit(async (v) => {
    try {
      await reverse.mutateAsync({ id, version, reason: v.reason.trim().replace(/\s+/g, " ") });
      toast.success(`Receipt ${docNo} reversed.`);
      onClose();
    } catch (e) {
      if (isApiError(e) && e.fieldErrors.length > 0) {
        const message = applyApiError(e, form.setError);
        if (message) onFailed(message);
        return;
      }
      onFailed(isApiError(e) ? (receiptProblem(e.code, e.detail) ?? problemMessage(e, "Couldn't reverse the receipt.")) : problemMessage(e, "Couldn't reverse the receipt."));
    }
  });

  return (
    <Dialog open onOpenChange={(o) => !o && !isSubmitting && onClose()}>
      <DialogContent
        title="Reverse this receipt?"
        description={`${docNo} for ${formatMoney(amount)}. The customer will owe you that amount again.`}
        hideClose
        footer={
          <>
            <DialogClose asChild>
              <Button variant="outline" disabled={isSubmitting}>Keep the receipt</Button>
            </DialogClose>
            <Button type="submit" form="reverse-form" variant="destructive" loading={isSubmitting} data-testid="reverse-confirm">
              Reverse receipt
            </Button>
          </>
        }
      >
        <Callout tone="warning">This cannot be undone. A reversed receipt stays on record but stops counting. To correct it, record a new receipt.</Callout>
        <form id="reverse-form" onSubmit={onSubmit} noValidate>
          <Field label="Why is it being reversed?" required error={errors.reason?.message} hint={`${length} of ${RECEIPT_REASON_MAX}`}>
            <Textarea rows={3} maxLength={RECEIPT_REASON_MAX} autoFocus data-testid="reverse-reason" {...form.register("reason")} />
          </Field>
        </form>
      </DialogContent>
    </Dialog>
  );
}
