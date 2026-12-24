"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm, type FieldValues, type Path, type UseFormSetError } from "react-hook-form";
import { isApiError, type BranchSettingsOptions, type BranchSettingsView } from "@marunthagam/api-client";
import { Button, Callout, Field, FieldGroup, Input, Select } from "@marunthagam/ui";
import { branchSettingsForm, type BranchSettingsForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateBranch, useUpdateBranch } from "../queries";
import { branchToForm, emptyBranchForm, formToBranchRequest } from "../utils";

const API_FIELDS = { TENANCY_BRANCH_CODE_TAKEN: "code", TENANCY_FIRM_NOT_FOUND: "companyId", TENANCY_FIRM_INACTIVE: "companyId" } as const;

/** Server field paths are "branch.name"; the form's are flat. */
const flat = <T extends FieldValues>(setError: UseFormSetError<T>): UseFormSetError<T> => ((name: Path<T>, error: Parameters<UseFormSetError<T>>[1], opts?: Parameters<UseFormSetError<T>>[2]) =>
  setError(String(name).replace(/^branch\./, "") as Path<T>, error, opts)) as UseFormSetError<T>;

/**
 * Add or edit one branch. A new branch goes to one of the firms that are switched on and takes that firm's state; the
 * firm can't change afterwards. Whether the code is already used is the API's answer. Esc closes the form.
 */
export function BranchForm({ branch, options, defaultCompanyId, onDone }: { branch?: BranchSettingsView; options: BranchSettingsOptions; defaultCompanyId?: string; onDone: () => void }) {
  const create = useCreateBranch();
  const update = useUpdateBranch();
  const [formError, setFormError] = useState<string | null>(null);
  const activeFirms = (options.firms ?? []).filter((f) => f.active);
  const form = useForm<BranchSettingsForm>({
    resolver: zodResolver(branchSettingsForm),
    defaultValues: branch ? branchToForm(branch) : { ...emptyBranchForm, companyId: defaultCompanyId ?? (activeFirms.length === 1 ? (activeFirms[0]?.id ?? "") : "") },
  });
  const { errors, isSubmitting } = form.formState;
  const companyId = form.watch("companyId");
  const firm = (options.firms ?? []).find((f) => f.id === (branch?.companyId ?? companyId));

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented && !document.querySelector("[role=listbox]")) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    if (!branch && !v.companyId) {
      form.setError("companyId", { message: "Choose the firm this branch belongs to." });
      return;
    }
    try {
      if (branch) await update.mutateAsync({ id: branch.id ?? "", body: formToBranchRequest(v), version: branch.version ?? 0 });
      else await create.mutateAsync({ companyId: v.companyId, branch: formToBranchRequest(v) });
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this branch. The list has been refreshed; close this form and try again.");
        return;
      }
      setFormError(applyApiError(e, flat(form.setError), API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-5" data-testid="branch-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <FieldGroup title="Branch">
        <Field label="Firm" error={errors.companyId?.message} hint={branch ? "A branch stays with its firm." : "The branch is in the firm's state."} required>
          <Controller
            control={form.control}
            name="companyId"
            render={({ field }) => (
              <Select
                ref={field.ref}
                value={branch?.companyId ?? field.value}
                onValueChange={field.onChange}
                options={(branch ? (options.firms ?? []) : activeFirms).map((f) => ({ value: f.id ?? "", label: f.gstin ? `${f.name} (${f.gstin})` : (f.name ?? "") }))}
                placeholder="Choose a firm"
                disabled={Boolean(branch)}
              />
            )}
          />
        </Field>
        <div className="grid gap-4 sm:grid-cols-[1fr_160px]">
          <Field label="Branch name" error={errors.name?.message} required>
            <Input autoComplete="off" autoFocus={!branch} {...form.register("name")} />
          </Field>
          <Field label="Code" error={errors.code?.message} hint="Letters and digits." required>
            <Input className="font-mono uppercase" maxLength={10} autoComplete="off" {...form.register("code", { setValueAs: (v: string) => v.toUpperCase() })} />
          </Field>
        </div>
      </FieldGroup>

      <FieldGroup title="Address">
        <Field label="Address line 1" error={errors.addressLine1?.message} required>
          <Input autoComplete="off" {...form.register("addressLine1")} />
        </Field>
        <Field label="Address line 2" error={errors.addressLine2?.message} optional>
          <Input autoComplete="off" {...form.register("addressLine2")} />
        </Field>
        <div className="grid gap-4 sm:grid-cols-3">
          <Field label="PIN code" error={errors.pin?.message} required>
            <Input inputMode="numeric" maxLength={6} className="font-mono" {...form.register("pin")} />
          </Field>
          <Field label="City" error={errors.city?.message} required>
            <Input {...form.register("city")} />
          </Field>
          <Field label="District" error={errors.district?.message} optional>
            <Input {...form.register("district")} />
          </Field>
        </div>
        <p className="text-[12.5px] text-ink-3" data-testid="branch-state">
          State: {firm?.stateName ?? "set by the firm"}
        </p>
      </FieldGroup>

      <FieldGroup title="Contact" description="Optional. For this branch's bills and its team.">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Phone" error={errors.phone?.message} optional>
            <Input prefix="+91" type="tel" inputMode="numeric" {...form.register("phone")} />
          </Field>
          <Field label="Email" error={errors.email?.message} optional>
            <Input type="email" inputMode="email" {...form.register("email")} />
          </Field>
        </div>
      </FieldGroup>

      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          {branch ? "Save" : "Add branch"}
        </Button>
      </div>
    </form>
  );
}
