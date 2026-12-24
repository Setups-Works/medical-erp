"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Textarea } from "@marunthagam/ui";
import { cancelOrderFormFor, type CancelOrderForm } from "@marunthagam/validation";
import { useCancelOrder } from "../queries";
import { isStale, orderErrorMessage } from "../utils";

export type OrderRef = { id: string; docNo: string; version: number };

/**
 * Cancel an order: a reason is required (1 to `reasonMax` characters, from the API's options). The order stays on record
 * and can't be changed again. Sends the version the person saw; if someone else changed the order first the API says so
 * and the dialog asks to reload.
 */
export function CancelOrderDialog({ order, reasonMax, onClose, onDone }: { order: OrderRef | null; reasonMax: number; onClose: () => void; onDone: (docNo: string) => void }) {
  return (
    <Dialog open={order !== null} onOpenChange={(o) => !o && onClose()}>
      {order && <CancelForm key={order.id} order={order} reasonMax={reasonMax} onClose={onClose} onDone={onDone} />}
    </Dialog>
  );
}

function CancelForm({ order, reasonMax, onClose, onDone }: { order: OrderRef; reasonMax: number; onClose: () => void; onDone: (docNo: string) => void }) {
  const cancel = useCancelOrder();
  const schema = useMemo(() => cancelOrderFormFor(reasonMax), [reasonMax]);
  const form = useForm<CancelOrderForm, unknown, { reason: string }>({ resolver: zodResolver(schema), defaultValues: { reason: "" } });
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const { errors, isSubmitting } = form.formState;
  const reason = form.watch("reason");

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await cancel.mutateAsync({ id: order.id, version: order.version, reason: v.reason });
      onDone(order.docNo);
    } catch (e) {
      if (isApiError(e) && e.code === "PURCHASE_ORDER_REASON_INVALID") return form.setError("reason", { type: "server", message: orderErrorMessage(e, "Check the reason.") });
      setStale(isStale(e));
      setFormError(orderErrorMessage(e, "Couldn't cancel the order. Try again."));
    }
  });

  return (
    <DialogContent
      title={`Cancel ${order.docNo}?`}
      description="The order stays on record as Cancelled and can't be changed again. This is kept in the audit trail."
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="po-cancel-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              Keep the order
            </Button>
            <Button type="submit" form="po-cancel-form" variant="destructive" loading={isSubmitting} data-testid="po-cancel-confirm">
              Cancel order
            </Button>
          </>
        )
      }
    >
      <form id="po-cancel-form" onSubmit={(e) => void onSubmit(e)} noValidate className="flex flex-col gap-3" data-testid="po-cancel-form">
        {formError && <Callout tone="critical">{formError}</Callout>}
        <Field label="Reason" error={errors.reason?.message} hint={`${reason.length} / ${reasonMax}`} required>
          <Textarea rows={3} autoFocus maxLength={reasonMax + 50} {...form.register("reason")} data-testid="po-cancel-reason" />
        </Field>
      </form>
    </DialogContent>
  );
}
