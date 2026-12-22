"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, Checkbox, DatePicker, Field, Input, Select, Textarea } from "@meno/ui";
import { licenseIssueForm, type LicenseIssueValues } from "@meno/validation";
import { problemMessage } from "@/lib/problem";
import { useIssueLicense } from "../licenseQueries";
import { LicenseKeyNotice } from "./LicenseKeyNotice";

type PlanOption = { id?: string; name?: string };
const EMPTY: LicenseIssueValues = { buyerName: "", buyerEmail: "", buyerPhone: "", buyerGstin: "", planId: "", startsAt: "", expiresAt: "", trial: false, maxUsers: "", maxBranches: "", maxDevices: "", notes: "", sendEmail: true };
const num = (v: string) => (v === "" ? undefined : Number(v));

/** Issue a license key (LIC-02). The key appears once, here. */
export function LicenseIssueForm({ plans, onDone }: { plans: PlanOption[]; onDone: () => void }) {
  const issue = useIssueLicense();
  // One key per opened form: pressing Issue twice can never sell two licenses.
  const [requestKey] = useState(() => crypto.randomUUID());
  const [error, setError] = useState<string | null>(null);
  const form = useForm<LicenseIssueValues>({ resolver: zodResolver(licenseIssueForm), defaultValues: EMPTY });
  const errors = form.formState.errors;

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await issue.mutateAsync({
        key: requestKey,
        body: {
          buyerName: v.buyerName,
          buyerEmail: v.buyerEmail,
          buyerPhone: v.buyerPhone || undefined,
          buyerGstin: v.buyerGstin || undefined,
          planId: v.planId,
          startsAt: v.startsAt || undefined,
          expiresAt: v.expiresAt || undefined,
          trial: v.trial,
          maxUsers: num(v.maxUsers),
          maxBranches: num(v.maxBranches),
          maxDevices: num(v.maxDevices),
          notes: v.notes || undefined,
          sendEmail: v.sendEmail,
        },
      });
    } catch (e) {
      setError(problemMessage(e, "Couldn't issue the license."));
    }
  });

  if (issue.data) {
    return (
      <div className="flex flex-col gap-3">
        {issue.data.key ? <LicenseKeyNotice licenseKey={issue.data.key} emailed={issue.data.emailed} /> : <Callout tone="info">This license was already issued. Re-issue the key if it was lost.</Callout>}
        <div className="flex justify-end">
          <Button type="button" onClick={onDone}>
            Done
          </Button>
        </div>
      </div>
    );
  }

  const date = (name: "startsAt" | "expiresAt", placeholder: string) => (
    <Controller control={form.control} name={name} render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder={placeholder} />} />
  );
  const check = (name: "trial" | "sendEmail", label: string) => (
    <label className="flex items-center gap-2 text-[13px] text-ink">
      <Controller control={form.control} name={name} render={({ field }) => <Checkbox ref={field.ref} checked={field.value} onChange={(e) => field.onChange(e.target.checked)} onBlur={field.onBlur} />} />
      {label}
    </label>
  );

  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-3" data-testid="license-issue">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Buyer name" error={errors.buyerName?.message}>
        <Input maxLength={200} {...form.register("buyerName")} />
      </Field>
      <Field label="Buyer email" error={errors.buyerEmail?.message}>
        <Input type="email" maxLength={254} {...form.register("buyerEmail")} />
      </Field>
      <Field label="Mobile (optional)" error={errors.buyerPhone?.message}>
        <Input inputMode="numeric" maxLength={10} {...form.register("buyerPhone")} />
      </Field>
      <Field label="GSTIN (optional)" error={errors.buyerGstin?.message}>
        <Input maxLength={15} {...form.register("buyerGstin")} />
      </Field>
      <Field label="Plan" error={errors.planId?.message}>
        <Controller control={form.control} name="planId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={plans.map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))} data-testid="license-plan" />} />
      </Field>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <Field label="Starts" error={errors.startsAt?.message}>
          {date("startsAt", "Today")}
        </Field>
        <Field label="Ends" error={errors.expiresAt?.message}>
          {date("expiresAt", "Plan's duration")}
        </Field>
      </div>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <Field label="Users" error={errors.maxUsers?.message}>
          <Input inputMode="numeric" placeholder="Plan's" {...form.register("maxUsers")} />
        </Field>
        <Field label="Branches" error={errors.maxBranches?.message}>
          <Input inputMode="numeric" placeholder="Plan's" {...form.register("maxBranches")} />
        </Field>
        <Field label="Devices" error={errors.maxDevices?.message}>
          <Input inputMode="numeric" placeholder="Plan's" {...form.register("maxDevices")} />
        </Field>
      </div>
      <Field label="Notes (optional)" error={errors.notes?.message}>
        <Textarea rows={2} maxLength={500} {...form.register("notes")} />
      </Field>
      {check("trial", "Trial license")}
      {check("sendEmail", "Email the key to the buyer")}
      <div className="flex justify-end">
        <Button type="submit" loading={issue.isPending} data-testid="license-issue-submit">
          Issue key
        </Button>
      </div>
    </form>
  );
}
