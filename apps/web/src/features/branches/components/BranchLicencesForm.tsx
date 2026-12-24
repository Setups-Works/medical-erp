"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { format } from "date-fns";
import { useEffect, useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type BranchSettingsOptions, type BranchSettingsView } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input } from "@marunthagam/ui";
import { branchLicencesForm, type BranchLicencesForm as LicencesFormValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSaveBranchLicences } from "../queries";

/**
 * The branch's own licences, one row per kind. A row with no number means the branch doesn't hold that kind; the firm's
 * licences (set at onboarding) are not changed here. Drug licences need an expiry in the future, FSSAI is 14 digits.
 */
export function BranchLicencesForm({ branch, options, onDone }: { branch: BranchSettingsView; options: BranchSettingsOptions; onDone: () => void }) {
  const save = useSaveBranchLicences();
  const [formError, setFormError] = useState<string | null>(null);
  const kinds = useMemo(() => (options.licenceKinds ?? []).map((k) => ({ kind: k.kind ?? "", label: k.label ?? "", expiryRequired: k.expiryRequired === true })), [options.licenceKinds]);
  const schema = useMemo(() => branchLicencesForm(kinds, format(new Date(), "yyyy-MM-dd")), [kinds]);
  const form = useForm<LicencesFormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      licences: kinds.map((k) => {
        const held = branch.licences?.find((l) => l.kind === k.kind);
        return { kind: k.kind, number: held?.number ?? "", validTo: held?.validTo ?? "" };
      }),
    },
  });
  const { errors, isSubmitting } = form.formState;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented && !document.querySelector("[role=listbox]")) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    const licences = v.licences.filter((l) => l.number.trim()).map((l) => ({ kind: l.kind as "DRUG_RETAIL", number: l.number.trim(), validTo: l.validTo || undefined }));
    try {
      await save.mutateAsync({ id: branch.id ?? "", body: { licences }, version: branch.version ?? 0 });
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this branch. The list has been refreshed; close this form and try again.");
        return;
      }
      setFormError(applyApiError(e, form.setError));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="branch-licences-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <p className="text-[12.5px] text-ink-3">Licences held by {branch.name} itself. Leave a number empty if the branch doesn&rsquo;t hold that kind.</p>
      {kinds.map((k, i) => (
        <div key={k.kind} className="grid gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)] sm:grid-cols-[1fr_180px]">
          <Field label={k.label} error={errors.licences?.[i]?.number?.message} optional>
            <Input autoComplete="off" className="font-mono" {...form.register(`licences.${i}.number`)} />
          </Field>
          <Field label="Valid until" error={errors.licences?.[i]?.validTo?.message} optional={!k.expiryRequired}>
            <Controller control={form.control} name={`licences.${i}.validTo`} render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="No expiry" />} />
          </Field>
        </div>
      ))}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          Save licences
        </Button>
      </div>
    </form>
  );
}
