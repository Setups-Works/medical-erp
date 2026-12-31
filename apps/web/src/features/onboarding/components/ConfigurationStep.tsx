"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import type { OnboardingOptions, SettingInfo } from "@marunthagam/api-client";
import { Field, Input, Segmented, Select, Textarea } from "@marunthagam/ui";
import { configurationStep, type SettingDefinition } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useConfiguration, useOnboardingOptions, useSaveConfiguration } from "../queries";
import { useGoNext } from "../useGoNext";
import { toSelect } from "../utils";
import { GstSetupSection } from "./GstSetupSection";
import { InvoicePreview } from "./InvoicePreview";
import { SeriesSetupSection } from "./SeriesSetupSection";
import { StepFrame } from "./StepFrame";

const FORM_ID = "configuration-form";

/** react-hook-form reads "." as nesting, so setting keys (stock.near_expiry_days) become flat field names. */
const toField = (key: string) => key.replaceAll(".", "__");
const toKey = (field: string) => field.replaceAll("__", ".");

/** Label and help come from the API (setting_definition); a key without one still renders, named after the key. */
const labelFor = (d: SettingInfo & { key: string }) => ({ label: d.label || d.key.split(".").pop()!.replace(/_/g, " ").replace(/^\w/, (c) => c.toUpperCase()), hint: d.help || undefined });

/** /onboarding/configuration (AUT-02, AUT-08): a form built from the setting definitions, grouped, with a live sample bill. */
export function ConfigurationStep() {
  const options = useOnboardingOptions();
  const current = useConfiguration();
  const save = useSaveConfiguration();
  const [formError, setFormError] = useState<string | null>(null);
  return (
    <StepFrame
      code="CONFIGURATION"
      formId={FORM_ID}
      saving={save.isPending}
      formError={formError}
      loading={options.isPending || current.isPending}
      loadError={options.error ?? current.error}
      onRetry={() => void Promise.all([options.refetch(), current.refetch()])}
    >
      {options.data && current.data && <ConfigurationFormView options={options.data} current={current.data} save={save} onError={setFormError} />}
    </StepFrame>
  );
}

function ConfigurationFormView({ options, current, save, onError }: { options: OnboardingOptions; current: Record<string, string>; save: ReturnType<typeof useSaveConfiguration>; onError: (m: string | null) => void }) {
  const goNext = useGoNext("CONFIGURATION");
  const defs = useMemo(() => (options.settings ?? []).filter((d): d is SettingInfo & { key: string } => Boolean(d.key)), [options.settings]);
  const lists = useMemo(() => options.lists ?? {}, [options.lists]);
  const schema = useMemo(() => configurationStep(defs.map((d) => ({ ...d, key: toField(d.key) })) as SettingDefinition[], lists), [defs, lists]);
  const form = useForm<Record<string, string>>({
    resolver: zodResolver(schema),
    defaultValues: Object.fromEntries(defs.map((d) => [toField(d.key), current[d.key] ?? d.defaultValue ?? ""])),
  });
  const { errors } = form.formState;
  const values = useWatch({ control: form.control });

  // Groups in the platform's order (setting_group list); a setting whose group is not listed yet still shows, under its code.
  const groups = useMemo(() => {
    const order = (lists.setting_group ?? []).map((g) => ({ code: g.code ?? "", label: g.label ?? "" }));
    const known = new Set(order.map((g) => g.code));
    const extra = [...new Set(defs.map((d) => d.groupCode ?? "").filter((c) => !known.has(c)))].map((c) => ({ code: c, label: c }));
    return [...order, ...extra].map((g) => ({ ...g, defs: defs.filter((d) => (d.groupCode ?? "") === g.code) })).filter((g) => g.defs.length > 0);
  }, [defs, lists]);

  const onSubmit = form.handleSubmit(async (submitted) => {
    onError(null);
    try {
      await save.mutateAsync(Object.fromEntries(Object.entries(submitted).map(([f, v]) => [toKey(f), v])));
    } catch (e) {
      onError(applyApiError(e, form.setError));
      return;
    }
    await goNext();
  });

  const yesNo = [
    { value: "true", label: "Yes" },
    { value: "false", label: "No" },
  ];
  const text = (key: string) => (values[toField(key)] ?? "").trim();
  const paper = values[toField("invoice.paper_size")] ?? "";
  const upi = text("invoice.upi_id");
  const upiDef = defs.find((d) => d.key === "invoice.upi_id");
  const upiOk = !upiDef?.pattern || new RegExp(upiDef.pattern).test(upi);

  return (
    <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_340px]">
      <div className="flex min-w-0 flex-col gap-7">
      <form id={FORM_ID} onSubmit={onSubmit} noValidate className="flex flex-col gap-7">
        {groups.map((g) => (
          <fieldset key={g.code} className="flex flex-col gap-5" data-testid={`config-group-${g.code}`}>
            <legend className="mb-1 text-[14px] font-medium text-ink">{g.label}</legend>
            {g.defs.map((d) => {
              const { label, hint } = labelFor(d);
              const name = toField(d.key);
              const error = errors[name]?.message;
              if (d.type === "BOOLEAN")
                return (
                  <Field key={d.key} label={label} hint={hint} error={error}>
                    <Controller control={form.control} name={name} render={({ field }) => <Segmented ref={field.ref} value={field.value} onValueChange={field.onChange} options={yesNo} aria-label={label} />} />
                  </Field>
                );
              if (d.type === "INTEGER")
                return (
                  <Field key={d.key} label={label} hint={hint ?? (d.min !== undefined && d.max !== undefined ? `${d.min} to ${d.max}.` : undefined)} error={error}>
                    <Input inputMode="numeric" className="font-mono sm:max-w-[140px]" {...form.register(name)} />
                  </Field>
                );
              if (d.type === "LIST") {
                const opts = toSelect(lists[d.listCode ?? ""]);
                return (
                  <Field key={d.key} label={label} hint={hint} error={error}>
                    <Controller
                      control={form.control}
                      name={name}
                      render={({ field }) =>
                        opts.length <= 3 ? (
                          <Segmented ref={field.ref} value={field.value} onValueChange={field.onChange} options={opts} aria-label={label} />
                        ) : (
                          <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={opts} className="sm:max-w-[280px]" />
                        )
                      }
                    />
                  </Field>
                );
              }
              if (d.type === "TEXT")
                return (
                  <Field key={d.key} label={label} hint={hint} error={error}>
                    {(d.max ?? 0) > 100 ? <Textarea rows={3} maxLength={d.max} {...form.register(name)} /> : <Input maxLength={d.max} {...form.register(name)} />}
                  </Field>
                );
              return (
                <Field key={d.key} label={label} hint={hint} error={error}>
                  <Input {...form.register(name)} />
                </Field>
              );
            })}
          </fieldset>
        ))}
        <p className="text-[12.5px] text-ink-3">
          A discount limit for each role is set in Settings. Your logo and how a bill looks are set in the print designer. Everything here can be changed in Settings at any time.
        </p>
      </form>
      <GstSetupSection />
      <SeriesSetupSection />
      </div>
      <div className="lg:sticky lg:top-4 lg:self-start">
        <InvoicePreview
          v={{
            paper,
            paperLabel: toSelect(lists.paper_size).find((o) => o.value === paper)?.label ?? "",
            headerLines: text("invoice.header_lines"),
            terms: text("invoice.terms"),
            bankDetails: text("invoice.bank_details"),
            upiId: upiOk ? upi : "",
            declaration: text("invoice.declaration"),
            roundTotal: values[toField("pricing.round_grand_total")] === "true",
            mrpInclusive: values[toField("pricing.mrp_inclusive")] !== "false",
          }}
        />
      </div>
    </div>
  );
}
