"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type Pharmacist, type PharmacistOptions } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, DatePicker, Field, Input, Select } from "@marunthagam/ui";
import { pharmacistForm, type PharmacistForm as PharmacistFormInput, type PharmacistValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSavePharmacist } from "../queries";
import { PHARMACIST_FIELD_FOR_CODE, PHARMACIST_VERSION_CONFLICT_TEXT, formToPharmacistRequest, pharmacistToForm } from "../pharmacists";

const ALL_BRANCHES = "all";

/**
 * Add or edit one pharmacist. Name, registration number and state council are required; the branch is optional (none =
 * every branch); the valid-until date is only a record and never blocks anything. Whether the registration is free is the
 * API's answer, shown under its field. Deactivating and reactivating are a button here, with a confirmation.
 */
const NO_LOGIN = "NONE";

export function PharmacistForm({ pharmacist, options, onDone }: { pharmacist?: Pharmacist; options: PharmacistOptions; /** `saved` is the pharmacist just added or edited; missing on cancel or a status change. */ onDone: (saved?: Pharmacist) => void }) {
  const save = useSavePharmacist();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<PharmacistFormInput, unknown, PharmacistValues>({ resolver: zodResolver(pharmacistForm), defaultValues: pharmacistToForm(pharmacist) });
  const { errors, isSubmitting } = form.formState;
  const states = (options.states ?? []).map((s) => ({ value: s.code ?? "", label: s.name ?? "" }));
  const branches = [{ value: ALL_BRANCHES, label: "All branches" }, ...(options.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const limits = options.limits;
  const validUntil = form.watch("validUntil");
  const [confirming, setConfirming] = useState(false);
  const isActive = pharmacist?.status !== "INACTIVE";

  // Deactivate / reactivate saves the record as it is stored (not the unsaved edits) with the other status.
  const changeStatus = async () => {
    if (!pharmacist) return;
    setFormError(null);
    try {
      const stored = pharmacistToForm(pharmacist);
      await save.mutateAsync({ id: pharmacist.id, version: pharmacist.version, body: formToPharmacistRequest(pharmacistForm.parse({ ...stored, active: !isActive })) });
      onDone();
    } catch (e) {
      setConfirming(false);
      setFormError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? PHARMACIST_VERSION_CONFLICT_TEXT : problemMessage(e, "Couldn't change the status. Try again."));
    }
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      onDone(await save.mutateAsync({ id: pharmacist?.id, version: pharmacist?.version, body: formToPharmacistRequest(v) }));
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError(PHARMACIST_VERSION_CONFLICT_TEXT);
        return;
      }
      // Business rules name their field on the problem (COMPLIANCE_*); Bean Validation answers with errors[].
      const field = (isApiError(e) && typeof e.problem.field === "string" ? e.problem.field : undefined) ?? (isApiError(e) ? PHARMACIST_FIELD_FOR_CODE[e.code ?? ""] : undefined);
      if (field) {
        form.setError(field as keyof PharmacistFormInput, { type: "server", message: problemMessage(e) });
        return;
      }
      setFormError(applyApiError(e, form.setError));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="pharmacist-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Name" error={errors.name?.message} required>
        <Input autoComplete="off" autoFocus data-testid="pharmacist-name" {...form.register("name")} />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Registration number" error={errors.regNo?.message} required>
          <Input autoComplete="off" className="font-mono" data-testid="pharmacist-reg-no" {...form.register("regNo")} />
        </Field>
        <Field label="State pharmacy council" error={errors.councilState?.message} hint="The state that issued the number." required>
          <Controller control={form.control} name="councilState" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={states} placeholder="Choose the state" />} />
        </Field>
        <Field label="Qualification" error={errors.qualification?.message} hint="For example B.Pharm or D.Pharm." optional>
          <Input autoComplete="off" {...form.register("qualification")} />
        </Field>
        <Field label="Mobile" error={errors.phone?.message} optional>
          <Input inputMode="numeric" maxLength={10} autoComplete="off" className="font-mono" data-testid="pharmacist-phone" {...form.register("phone")} />
        </Field>
        <Field label="Usually works at" error={errors.branchId?.message} hint="Leave as all branches if the pharmacist works at every branch." optional>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value || ALL_BRANCHES} onValueChange={(v) => field.onChange(v === ALL_BRANCHES ? "" : v)} options={branches} />} />
        </Field>
        {(options.logins ?? []).length > 0 && (
          <Field label="Signs in as" error={errors.userId?.message} hint="Counter bills made with this login record this pharmacist." optional>
            <Controller control={form.control} name="userId" render={({ field }) => <Select ref={field.ref} value={field.value || NO_LOGIN} onValueChange={(v) => field.onChange(v === NO_LOGIN ? "" : v)} options={[{ value: NO_LOGIN, label: "No login" }, ...(options.logins ?? []).map((l) => ({ value: l.id ?? "", label: l.name ?? "" }))]} />} />
          </Field>
        )}
        <Field
          label="Registration valid until"
          error={errors.validUntil?.message}
          hint={`Only a record: nothing is blocked. It is marked when it has passed or ends within ${limits?.expiryWarningDays ?? 60} days.`}
          optional
        >
          <div className="flex items-center gap-1">
            <Controller control={form.control} name="validUntil" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={limits?.earliestValidUntil} max={limits?.latestValidUntil} />} />
            {validUntil && (
              <Button variant="ghost" size="sm" onClick={() => form.setValue("validUntil", "", { shouldDirty: true })} data-testid="pharmacist-clear-date">
                Clear
              </Button>
            )}
          </div>
        </Field>
      </div>
      <Field label="Notes" error={errors.notes?.message} optional>
        <Input autoComplete="off" {...form.register("notes")} />
      </Field>

      <div className="flex flex-wrap items-center justify-between gap-1">
        {pharmacist ? (
          <Button variant="outline" size="sm" onClick={() => setConfirming(true)} data-testid="pharmacist-status-button">
            {isActive ? "Deactivate" : "Reactivate"}
          </Button>
        ) : (
          <span />
        )}
        <span className="flex items-center gap-1">
          <Button variant="ghost" size="sm" onClick={() => onDone()}>
            Cancel
          </Button>
          <Button type="submit" size="sm" loading={isSubmitting} data-testid="pharmacist-save">
            Save
          </Button>
        </span>
      </div>
      {pharmacist && (
        <ConfirmDialog
          open={confirming}
          onOpenChange={setConfirming}
          title={isActive ? "Deactivate this pharmacist?" : "Reactivate this pharmacist?"}
          description={
            isActive
              ? "Billing will no longer offer this pharmacist. The record stays and can be reactivated. Other unsaved changes in this form are not saved."
              : "Billing will offer this pharmacist again. Other unsaved changes in this form are not saved."
          }
          confirmLabel={isActive ? "Deactivate" : "Reactivate"}
          tone={isActive ? "destructive" : "default"}
          pending={save.isPending}
          onConfirm={() => void changeStatus()}
        />
      )}
    </form>
  );
}
