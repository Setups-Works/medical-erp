"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { ServiceItemView } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input } from "@marunthagam/ui";
import { serviceItemForm, type ServiceItemFormValues } from "@marunthagam/validation";
import { isApiError } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";
import { useSaveServiceItem } from "../queries";

const FIELDS = ["name", "sacCode", "rate", "gstRate"] as const;

/** One service: its SAC, price and GST are the business's own entries (R-34). The price includes GST, like an MRP. */
export function ServiceForm({ service, onDone }: { service?: ServiceItemView; onDone: () => void }) {
  const save = useSaveServiceItem();
  const [failure, setFailure] = useState<string | null>(null);
  const form = useForm<ServiceItemFormValues>({
    resolver: zodResolver(serviceItemForm),
    defaultValues: { name: service?.name ?? "", sacCode: service?.sacCode ?? "", rate: service?.rate ?? "", gstExempt: service?.gstExempt ?? false, gstRate: service?.gstExempt ? "" : (service?.gstRate ?? ""), active: service?.active ?? true },
  });
  const { errors } = form.formState;
  const exempt = form.watch("gstExempt");
  const submit = form.handleSubmit(async (v) => {
    setFailure(null);
    try {
      await save.mutateAsync({ id: service?.id, version: service?.version, service: { ...v, gstRate: v.gstExempt ? undefined : v.gstRate } });
      onDone();
    } catch (e) {
      const message = problemMessage(e, "Couldn't save the service. Try again.");
      const named = isApiError(e) ? FIELDS.find((f) => f === e.problem.field) : undefined;
      if (named) form.setError(named, { type: "server", message });
      else setFailure(message);
    }
  });
  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-3" data-testid="pos-service-form">
      {failure && <Callout tone="critical">{failure}</Callout>}
      <Field label="Name" required error={errors.name?.message}><Input autoFocus autoComplete="off" maxLength={100} data-testid="pos-service-name" {...form.register("name")} /></Field>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="SAC" required error={errors.sacCode?.message} hint="6 digits, starts with 99."><Input inputMode="numeric" maxLength={6} className="font-mono" data-testid="pos-service-sac" {...form.register("sacCode")} /></Field>
        <Field label="Price with GST" required error={errors.rate?.message}><Input prefix="₹" inputMode="decimal" data-testid="pos-service-rate" {...form.register("rate")} /></Field>
      </div>
      <label className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10"><Checkbox {...form.register("gstExempt")} data-testid="pos-service-exempt" />Exempt from GST</label>
      {!exempt && <Field label="GST rate %" required error={errors.gstRate?.message}><Input inputMode="decimal" maxLength={6} data-testid="pos-service-gst" {...form.register("gstRate")} /></Field>}
      <label className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10"><Checkbox {...form.register("active")} />Offer it at the counter</label>
      <div className="flex justify-end gap-2">
        <Button variant="outline" onClick={onDone}>Back</Button>
        <Button type="submit" loading={save.isPending} data-testid="pos-service-save">Save service</Button>
      </div>
    </form>
  );
}
