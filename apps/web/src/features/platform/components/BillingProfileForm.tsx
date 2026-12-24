"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { BillingProfile } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, Skeleton, Textarea } from "@marunthagam/ui";
import { billingProfileForm, type BillingProfileValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useBillingProfile, useSaveBillingProfile } from "../licenseInvoiceQueries";

function Form({ profile, onDone }: { profile?: BillingProfile; onDone: () => void }) {
  const save = useSaveBillingProfile();
  const form = useForm<BillingProfileValues>({
    resolver: zodResolver(billingProfileForm),
    defaultValues: {
      effectiveFrom: "",
      legalName: profile?.legalName ?? "",
      address: profile?.address ?? "",
      gstin: profile?.gstin ?? "",
      sacCode: profile?.sacCode ?? "",
      gstRate: profile?.gstRate === undefined ? "" : String(profile.gstRate),
      invoicePrefix: profile?.invoicePrefix ?? "",
      creditPrefix: profile?.creditPrefix ?? "",
    },
  });
  const errors = form.formState.errors;
  const [error, setError] = useState<string | null>(null);
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
      onDone();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  const input = (name: "legalName" | "gstin" | "sacCode" | "gstRate" | "invoicePrefix" | "creditPrefix", label: string, hint?: string) => (
    <Field label={label} hint={hint} error={errors[name]?.message}>
      <Input {...form.register(name)} />
    </Field>
  );
  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-3" data-testid="billing-profile">
      {error && <Callout tone="critical">{error}</Callout>}
      <Callout tone="info">Confirm the service code and rate with your CA: they are printed on every invoice.</Callout>
      {input("legalName", "Marunthagam's legal name")}
      <Field label="Address" error={errors.address?.message}>
        <Textarea rows={2} maxLength={500} {...form.register("address")} />
      </Field>
      {input("gstin", "GSTIN")}
      {input("sacCode", "Service code (SAC)")}
      {input("gstRate", "GST rate %")}
      {input("invoicePrefix", "Invoice prefix", "Up to 4 letters or digits.")}
      {input("creditPrefix", "Credit note prefix")}
      <Field label="In force from" error={errors.effectiveFrom?.message}>
        <Controller control={form.control} name="effectiveFrom" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Today" />} />
      </Field>
      <div className="flex justify-end">
        <Button type="submit" loading={save.isPending}>
          Save
        </Button>
      </div>
    </form>
  );
}

/** Marunthagam's own GST details, used on license invoices. */
export function BillingProfileForm({ onDone }: { onDone: () => void }) {
  const profile = useBillingProfile();
  if (profile.isError) return <Callout tone="critical">{problemMessage(profile.error, "Couldn't load the billing details.")}</Callout>;
  if (profile.isPending) return <Skeleton className="h-40" />;
  return <Form profile={profile.data.profile ?? undefined} onDone={onDone} />;
}
