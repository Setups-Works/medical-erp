"use client";

import { useState } from "react";
import { Controller, useForm, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { Plan } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select } from "@marunthagam/ui";
import { planFeatures, planForm, type PlanFormValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSavePlan } from "../planQueries";

export const EDITIONS = [
  { value: "RETAIL", label: "Retail" },
  { value: "WHOLESALE", label: "Wholesale" },
  { value: "BOTH", label: "Retail and wholesale" },
];

const API_FIELDS = {
  SUBSCRIPTION_PLAN_CODE_INVALID: "code",
  SUBSCRIPTION_PLAN_EXISTS: "code",
  SUBSCRIPTION_PLAN_NAME_INVALID: "name",
  SUBSCRIPTION_PLAN_FEATURES_INVALID: "features",
  SUBSCRIPTION_PLAN_DURATION_INVALID: "durationMonths",
  SUBSCRIPTION_PLAN_GRACE_INVALID: "graceDays",
  SUBSCRIPTION_PLAN_PRICE_INVALID: "listPrice",
  SUBSCRIPTION_PLAN_DATES_INVALID: "validTo",
} as const;

const num = (v: string) => (v === "" ? undefined : Number(v));
const str = (v: number | null | undefined) => (v == null ? "" : String(v));
const EDITION_VALUES = ["RETAIL", "WHOLESALE", "BOTH"] as const;

/** Add or change a plan. The code is fixed once the plan exists. */
export function PlanForm({ plan, onDone }: { plan?: Plan; onDone: () => void }) {
  const save = useSavePlan();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<PlanFormValues>({
    resolver: zodResolver(planForm),
    defaultValues: {
      code: plan?.code ?? "",
      name: plan?.name ?? "",
      edition: EDITION_VALUES.find((e) => e === plan?.edition) ?? "RETAIL",
      maxUsers: str(plan?.maxUsers),
      maxBranches: str(plan?.maxBranches),
      maxDevices: str(plan?.maxDevices),
      maxInvoicesPerMonth: str(plan?.maxInvoicesPerMonth),
      features: (plan?.features ?? []).join(", "),
      durationMonths: str(plan?.durationMonths),
      graceDays: str(plan?.graceDays),
      listPrice: plan?.listPrice ?? "",
      active: plan?.active ?? true,
      validFrom: plan?.validFrom ?? "",
      validTo: plan?.validTo ?? "",
    },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({
        id: plan?.id,
        version: plan?.version ?? 0,
        body: {
          code: v.code,
          name: v.name,
          edition: v.edition,
          maxUsers: num(v.maxUsers),
          maxBranches: num(v.maxBranches),
          maxDevices: num(v.maxDevices),
          maxInvoicesPerMonth: num(v.maxInvoicesPerMonth),
          features: planFeatures(v.features),
          durationMonths: Number(v.durationMonths),
          graceDays: Number(v.graceDays),
          listPrice: v.listPrice,
          currency: plan?.currency,
          active: v.active,
          validFrom: v.validFrom,
          validTo: v.validTo || undefined,
        },
      });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  const text = (name: Path<PlanFormValues>, label: string, extra: React.ComponentProps<typeof Input> = {}, hint?: string) => (
    <Field label={label} hint={hint} error={errors[name]?.message}>
      <Input autoComplete="off" data-testid={`plan-${name}`} {...extra} {...form.register(name)} />
    </Field>
  );
  const number = { inputMode: "numeric" as const, className: "font-mono" };

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3">
      {formError && <Callout tone="critical">{formError}</Callout>}
      {text("code", "Code", { disabled: !!plan, className: "font-mono", spellCheck: false }, plan ? "The code can't change." : "For example RETAIL_STD_1Y.")}
      {text("name", "Name", { maxLength: 100 })}
      <Field label="Edition" error={errors.edition?.message}>
        <Controller control={form.control} name="edition" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={EDITIONS} />} />
      </Field>
      <div className="grid gap-3 sm:grid-cols-2">
        {text("maxUsers", "Users", number, "Empty: no limit.")}
        {text("maxBranches", "Branches", number, "Empty: no limit.")}
        {text("maxDevices", "Devices", number, "Empty: no limit.")}
        {text("maxInvoicesPerMonth", "Bills a month", number, "Empty: no limit.")}
        {text("durationMonths", "Duration (months)", number)}
        {text("graceDays", "Grace days", number)}
        {text("listPrice", "List price (₹)", { inputMode: "decimal", className: "font-mono" })}
      </div>
      {text("features", "Features", { className: "font-mono", spellCheck: false }, "Codes separated by commas, for example OFFLINE_BILLING.")}
      <div className="grid gap-3 sm:grid-cols-2">
        {text("validFrom", "On sale from", { type: "date" })}
        {text("validTo", "Until", { type: "date" }, "Empty: no end date.")}
      </div>
      {plan && (
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" {...form.register("active")} />
          <span>Active</span>
        </label>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="plan-save">
          Save
        </Button>
      </div>
    </form>
  );
}
