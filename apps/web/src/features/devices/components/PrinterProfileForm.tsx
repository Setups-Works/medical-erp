"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type DeviceOptions, type PrinterProfile } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select } from "@marunthagam/ui";
import { DEVICE_NAME_MAX, printerProfileForm, type PrinterProfileFormInput, type PrinterProfileFormValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useChangePrinterProfile, useCreatePrinterProfile } from "../queries";
import { PROFILE_CODE_FIELDS, STALE_MESSAGE } from "../utils";

/** Add or edit one printer profile (inside a drawer). The branch is fixed once the profile exists. */
export function PrinterProfileForm({ profile, options, onDone, onReload }: { profile?: PrinterProfile; options: DeviceOptions; onDone: () => void; onReload: () => void }) {
  const create = useCreatePrinterProfile();
  const change = useChangePrinterProfile();
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const branches = options.branches ?? [];
  const maxCopies = options.maxCopies ?? 1;
  const form = useForm<PrinterProfileFormInput, unknown, PrinterProfileFormValues>({
    resolver: zodResolver(printerProfileForm(maxCopies)),
    defaultValues: {
      branchId: profile?.branchId ?? (branches.length === 1 ? (branches[0]?.id ?? "") : ""),
      name: profile?.name ?? "",
      paperSize: profile?.paperSize ?? "",
      copies: String(profile?.copies ?? 1),
      autoCut: profile?.autoCut ?? false,
      active: profile?.active ?? true,
    },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setStale(false);
    try {
      if (profile) await change.mutateAsync({ id: profile.id ?? "", version: profile.version ?? 0, body: { name: v.name, paperSize: v.paperSize, copies: v.copies, autoCut: v.autoCut, active: v.active } });
      else await create.mutateAsync({ branchId: v.branchId, name: v.name, paperSize: v.paperSize, copies: v.copies, autoCut: v.autoCut });
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") return setStale(true);
      setFormError(applyApiError(e, form.setError, PROFILE_CODE_FIELDS));
      return;
    }
    onDone();
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="printer-profile-form">
      {stale && (
        <Callout tone="warning" action={<Button variant="outline" size="sm" onClick={onReload}>Reload</Button>}>
          {STALE_MESSAGE}
        </Callout>
      )}
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Branch" error={errors.branchId?.message} hint={profile ? "A profile stays with its branch." : undefined} required>
        <Controller
          control={form.control}
          name="branchId"
          render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} disabled={Boolean(profile)} placeholder="Choose a branch" options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />}
        />
      </Field>
      <Field label="Profile name" error={errors.name?.message} hint="For example Receipt printer." required>
        <Input autoComplete="off" autoFocus maxLength={DEVICE_NAME_MAX} {...form.register("name")} />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Paper size" error={errors.paperSize?.message} required>
          <Controller
            control={form.control}
            name="paperSize"
            render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} placeholder="Choose a paper size" options={(options.paperSizes ?? []).map((p) => ({ value: p.code ?? "", label: p.label ?? "" }))} />}
          />
        </Field>
        <Field label="Copies of each bill" error={errors.copies?.message} hint={`1 to ${maxCopies}.`} required>
          <Input inputMode="numeric" autoComplete="off" maxLength={3} {...form.register("copies")} />
        </Field>
      </div>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" {...form.register("autoCut")} />
        <span>
          Cut the paper after each bill
          <span className="block text-[12.5px] text-ink-3">Only thermal printers have a cutter.</span>
        </span>
      </label>
      {profile && (
        <div className="flex flex-col gap-1">
          <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
            <Checkbox className="mt-0.5" {...form.register("active")} />
            <span>Active</span>
          </label>
          {errors.active?.message && (
            <p className="text-[12.5px] text-critical" role="alert">
              {errors.active.message}
            </p>
          )}
        </div>
      )}
      <div className="flex items-center justify-end gap-2">
        <Button type="button" variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting} data-testid="printer-profile-save">
          {profile ? "Save changes" : "Add printer profile"}
        </Button>
      </div>
    </form>
  );
}
