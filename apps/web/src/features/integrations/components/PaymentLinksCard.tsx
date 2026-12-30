"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge, Button, Callout, Card, Checkbox, Field, Input, formatDate } from "@marunthagam/ui";
import { paymentGatewayForm, type PaymentGatewayValues } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** ADM-01: the payment link provider: keys, test, status and last error. */
export function PaymentLinksCard() {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const status = useQuery({ queryKey: keys.paymentGateway, queryFn: () => api.get("/api/v1/payment-gateway") });
  const form = useForm<PaymentGatewayValues>({ resolver: zodResolver(paymentGatewayForm), defaultValues: { keyId: "", keySecret: "", enabled: true } });
  const save = useMutation({ mutationFn: (v: PaymentGatewayValues) => api.put("/api/v1/payment-gateway", { body: v }), onSuccess: (d) => { qc.setQueryData(keys.paymentGateway, d); void qc.invalidateQueries({ queryKey: keys.pos.gateway }); } });
  const test = useMutation({ mutationFn: () => api.post("/api/v1/payment-gateway/test"), onSuccess: (d) => qc.setQueryData(keys.paymentGateway, d) });
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
      form.reset();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  const d = status.data;
  const errors = form.formState.errors;
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid="integration-Payment links">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[14px] font-medium text-ink">Payment links (Razorpay)</h2>
        {d && <Badge tint={d.enabled ? "green" : undefined}>{!d.connected ? "Not set up" : d.enabled ? "On" : "Off"}</Badge>}
      </div>
      <p className="text-[12.5px] text-ink-3">Takes UPI payments at the counter: on a bill choose UPI and press Save. The Razorpay QR opens, and the bill saves once it is paid. With live keys customers scan it in any UPI app, once Razorpay support has switched on QR Codes for your account. Test keys (rzp_test_) move no real money and open a test page instead.</p>
      {status.isError && <Callout tone="critical">{problemMessage(status.error, "Couldn't load the status.")}</Callout>}
      {test.isError && <Callout tone="critical">{problemMessage(test.error, "Couldn't test the keys.")}</Callout>}
      {error && <Callout tone="critical">{error}</Callout>}
      {d?.keyId && <p className="text-[12.5px] text-ink-2">Key: {d.keyId}</p>}
      {d?.lastError && <p className="text-[12.5px] text-ink-2">Last error: {d.lastError}</p>}
      {d?.lastOkAt && <p className="text-[12.5px] text-ink-3">Last worked {formatDate(d.lastOkAt)}</p>}
      <form noValidate onSubmit={submit} className="flex flex-col gap-2">
        <Field label="Key id" error={errors.keyId?.message}>
          <Input maxLength={60} autoComplete="off" {...form.register("keyId")} />
        </Field>
        <Field label="Key secret" error={errors.keySecret?.message}>
          <Input type="password" maxLength={200} autoComplete="new-password" {...form.register("keySecret")} />
        </Field>
        <label className="flex items-center gap-2 text-[13px] text-ink">
          <Checkbox {...form.register("enabled")} />
          Switched on
        </label>
        <div className="flex flex-wrap gap-2">
          <Button type="submit" size="sm" loading={save.isPending}>
            Save keys
          </Button>
          <Button size="sm" variant="ghost" loading={test.isPending} disabled={!d?.connected} onClick={() => test.mutate()}>
            Test payment keys
          </Button>
        </div>
      </form>
    </Card>
  );
}
