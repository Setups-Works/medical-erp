"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import type { TradeOrderDetail } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Textarea } from "@marunthagam/ui";
import { withdrawOrderForm, type WithdrawOrderValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useWithdrawOrder } from "../queries";

export function WithdrawOrderDialog({ order, onClose }: { order: TradeOrderDetail | null; onClose: () => void }) {
  return (
    <Dialog open={order !== null} onOpenChange={(o) => !o && onClose()}>
      {order && <WithdrawForm order={order} onClose={onClose} />}
    </Dialog>
  );
}

function WithdrawForm({ order, onClose }: { order: TradeOrderDetail; onClose: () => void }) {
  const withdraw = useWithdrawOrder();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<WithdrawOrderValues>({ resolver: zodResolver(withdrawOrderForm), defaultValues: { reason: "" } });
  const closed = order.status === "REFUSED" || order.status === "WITHDRAWN";
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await withdraw.mutateAsync({ id: order.id ?? "", reason: v.reason });
      toast.success(closed ? "Purchase order cancelled." : "Order withdrawn.");
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, { TRADE_REASON_INVALID: "reason" }));
    }
  });
  return (
    <DialogContent
      title={closed ? `Cancel ${order.purchaseOrderNo}?` : `Withdraw ${order.purchaseOrderNo}?`}
      description={closed ? "The purchase order is cancelled and stays on record." : `${order.distributorName} sees the reason if they already have the order. The purchase order is cancelled too.`}
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose} disabled={withdraw.isPending}>
            Keep it
          </Button>
          <Button type="submit" form="trade-withdraw-form" variant="destructive" loading={withdraw.isPending} data-testid="trade-withdraw-confirm">
            {closed ? "Cancel purchase order" : "Withdraw"}
          </Button>
        </>
      }
    >
      <form id="trade-withdraw-form" noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Reason" error={form.formState.errors.reason?.message} required>
          <Textarea rows={3} autoFocus {...form.register("reason")} data-testid="trade-withdraw-reason" />
        </Field>
      </form>
    </DialogContent>
  );
}
