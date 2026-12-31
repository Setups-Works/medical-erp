"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError, type OnlinePayment } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Field, Input, Select, formatMoney } from "@marunthagam/ui";
import { onlineRefundForm, type OnlineRefundValues } from "@marunthagam/validation";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError } from "@/lib/problem";
import { useRefundOnlinePayment } from "../queries";

const LOOSE = "LOOSE";

/** Sends money back. Money on a bill names the posted credit note it pays out; money on no bill needs none. */
export function RefundForm({ payment }: { payment: OnlinePayment }) {
  const loose = Number(payment.refundable) > 0;
  const options = [
    ...(loose ? [{ value: LOOSE, label: `Not on a bill · ${formatMoney(payment.refundable)}`, left: payment.refundable ?? "0" }] : []),
    ...(payment.notes ?? []).map((n) => ({ value: n.id ?? "", label: `Credit note ${n.docNo} · ${formatMoney(n.left)}`, left: n.left ?? "0" })),
  ];
  const first = options[0]!;
  const form = useForm<OnlineRefundValues>({ resolver: zodResolver(onlineRefundForm), defaultValues: { amount: first.left, creditNoteId: first.value, reason: "" } });
  const [asking, setAsking] = useState<OnlineRefundValues | null>(null);
  const [error, setError] = useState<string | null>(null);
  const key = useIdempotencyKey();
  const refund = useRefundOnlinePayment(payment.id ?? "");
  const errors = form.formState.errors;
  const send = async () => {
    if (!asking) return;
    setError(null);
    try {
      const now = await refund.mutateAsync({ key: key.get(), body: { amount: asking.amount, reason: asking.reason, creditNoteId: asking.creditNoteId === LOOSE ? undefined : asking.creditNoteId } });
      key.reset();
      const last = now.refunds?.at(-1);
      if (last?.status === "FAILED") toast.error(last.failure ?? "Razorpay refused this refund.");
      else if (last?.status === "STARTING") toast.warning("Razorpay did not answer. The refund may be on its way: ask again before sending another.");
      else toast.success(`${formatMoney(asking.amount)} is on its way back to the customer.`);
    } catch (e) {
      // Without an answer the same key is used again, so a retry can't send the money twice.
      if (isApiError(e) && e.status !== 0) key.reset();
      setError(applyApiError(e, form.setError));
    } finally {
      setAsking(null);
    }
  };
  return (
    <form noValidate className="flex flex-col gap-3 border-t border-line pt-4" onSubmit={form.handleSubmit((v) => setAsking(v))} data-testid="online-refund-form">
      <h3 className="text-[14px] font-medium text-ink">Send money back</h3>
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="What it is for" error={errors.creditNoteId?.message}>
        <Select value={form.watch("creditNoteId")} options={options} data-testid="online-refund-for"
          onValueChange={(v) => { form.setValue("creditNoteId", v); form.setValue("amount", options.find((o) => o.value === v)?.left ?? ""); }} />
      </Field>
      <Field label="Amount" required error={errors.amount?.message}><Input inputMode="decimal" className="text-right font-mono" {...form.register("amount")} data-testid="online-refund-amount" /></Field>
      <Field label="Reason" required error={errors.reason?.message}><Input maxLength={200} {...form.register("reason")} data-testid="online-refund-reason" /></Field>
      <div><Button type="submit" loading={refund.isPending} data-testid="online-refund-send">Send back</Button></div>
      <ConfirmDialog open={asking !== null} onOpenChange={(o) => !o && setAsking(null)} title={`Send ${formatMoney(asking?.amount)} back?`}
        description="Razorpay returns it to the account the customer paid from. This can’t be undone. Don’t also give the money in cash." confirmLabel="Send back" pending={refund.isPending} onConfirm={() => void send()} />
    </form>
  );
}
