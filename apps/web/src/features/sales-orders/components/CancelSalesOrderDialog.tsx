"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Textarea } from "@marunthagam/ui";
import { cancelSalesOrderFormFor, type CancelSalesOrderForm } from "@marunthagam/validation";
import { useCancelSalesOrder } from "../queries";
import { isStale, salesOrderErrorMessage } from "../utils";

export type SalesOrderRef = { id: string; docNo: string; version: number };

/**
 * Cancel an order: a reason is required (1 to `reasonMax` characters, from the API's options). The order stays on record
 * and can't be changed again. Sends the version the person saw; if someone else changed the order first the API says so
 * and the dialog asks to reload.
 */
export function CancelSalesOrderDialog({ order, reasonMax, onClose, onDone }: { order: SalesOrderRef | null; reasonMax: number; onClose: () => void; onDone: (docNo: string) => void }) {
  return (
    <Dialog open={order !== null} onOpenChange={(o) => !o && onClose()}>
      {order && <CancelForm key={order.id} order={order} reasonMax={reasonMax} onClose={onClose} onDone={onDone} />}
    </Dialog>
  );
}

function CancelForm({ order, reasonMax, onClose, onDone }: { order: SalesOrderRef; reasonMax: number; onClose: () => void; onDone: (docNo: string) => void }) {
  const cancel = useCancelSalesOrder();
  const schema = useMemo(() => cancelSalesOrderFormFor(reasonMax), [reasonMax]);
  const form = useForm<CancelSalesOrderForm, unknown, { reason: string }>({ resolver: zodResolver(schema), defaultValues: { reason: "" } });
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
      if (isApiError(e) && e.code === "SALES_ORDER_REASON_INVALID") return form.setError("reason", { type: "server", message: salesOrderErrorMessage(e, "Check the reason.") });
      setStale(isStale(e));
      setFormError(salesOrderErrorMessage(e, "Couldn't cancel the order. Try again."));
    }
  });

  return (
    <DialogContent
      title={`Cancel ${order.docNo}?`}
      description="The order stays on record as Cancelled and can't be changed again. A confirmed order gives its credit back to the customer. This is kept in the audit trail."
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="so-cancel-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              Keep the order
            </Button>
            <Button type="submit" form="so-cancel-form" variant="destructive" loading={isSubmitting} data-testid="so-cancel-confirm">
              Cancel order
            </Button>
          </>
        )
      }
    >
      <form id="so-cancel-form" onSubmit={(e) => void onSubmit(e)} noValidate className="flex flex-col gap-3" data-testid="so-cancel-form">
        {formError && <Callout tone="critical">{formError}</Callout>}
        <Field label="Reason" error={errors.reason?.message} hint={`${reason.length} / ${reasonMax}`} required>
          <Textarea rows={3} autoFocus maxLength={reasonMax + 50} {...form.register("reason")} data-testid="so-cancel-reason" />
        </Field>
      </form>
    </DialogContent>
  );
}
