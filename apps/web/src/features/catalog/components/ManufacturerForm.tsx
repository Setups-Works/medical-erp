"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type Manufacturer } from "@meno/api-client";
import { Button, Callout, Checkbox, Field, Input, Textarea } from "@meno/ui";
import { manufacturerForm, type ManufacturerForm as ManufacturerFormInput, type ManufacturerValues } from "@meno/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateManufacturer, useUpdateManufacturer } from "../queries";
import { emptyManufacturerForm, formToManufacturerRequest, manufacturerToForm } from "../utils";

const API_FIELDS = {
  CATALOG_MANUFACTURER_NAME_TAKEN: "name",
  CATALOG_GSTIN_TAKEN: "gstin",
  CATALOG_GSTIN_INVALID: "gstin",
  CATALOG_GSTIN_STATE_UNKNOWN: "gstin",
  CATALOG_COMPANY_ROLE_REQUIRED: "manufacturer",
} as const;

/**
 * Add or edit one company: name, whether it makes and / or sells medicines, GSTIN, contact person, mobile, email, address
 * and (when editing) active. The GSTIN gets the same checks as the API (shape, PAN, check character); whether its state
 * code exists and whether another company has it are the API's answers, shown under the field. Esc closes the form.
 */
export function ManufacturerForm({ company, onDone }: { company?: Manufacturer; onDone: () => void }) {
  const create = useCreateManufacturer();
  const update = useUpdateManufacturer();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ManufacturerFormInput, unknown, ManufacturerValues>({ resolver: zodResolver(manufacturerForm), defaultValues: company ? manufacturerToForm(company) : emptyManufacturerForm });
  const { errors, isSubmitting } = form.formState;

  // Esc closes the form from anywhere (focus can sit on the Save button or the page after a failed save).
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const body = formToManufacturerRequest(v);
      if (company) await update.mutateAsync({ id: company.id ?? "", body, version: company.version ?? 0 });
      else await create.mutateAsync(body);
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this company. The list has been refreshed; close this form and try again.");
        return;
      }
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="manufacturer-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 md:grid-cols-2">
        <Field label="Company name" error={errors.name?.message} required className="md:col-span-2">
          <Input autoComplete="off" autoFocus {...form.register("name")} />
        </Field>
        <fieldset className="flex flex-col gap-1 md:col-span-2">
          <legend className="mb-1 text-[13px] font-medium text-ink">What does it do?</legend>
          <label className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
            <Checkbox {...form.register("manufacturer")} />
            Makes medicines (manufacturer)
          </label>
          <label className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
            <Checkbox {...form.register("marketer")} />
            Sells medicines under its own name (marketer)
          </label>
          {errors.manufacturer?.message && (
            <p role="alert" className="text-[12.5px] text-critical">
              {errors.manufacturer.message}
            </p>
          )}
        </fieldset>
        <Field label="GSTIN" error={errors.gstin?.message} hint="15 characters, for example 33AAJCN0778N1ZZ." optional>
          <Input autoComplete="off" className="font-mono uppercase" {...form.register("gstin")} />
        </Field>
        <Field label="Contact person" error={errors.contactPerson?.message} optional>
          <Input autoComplete="off" {...form.register("contactPerson")} />
        </Field>
        <Field label="Mobile number" error={errors.phone?.message} hint="10 digits starting with 6, 7, 8 or 9." optional>
          <Input inputMode="tel" autoComplete="off" className="font-mono" {...form.register("phone")} />
        </Field>
        <Field label="Email" error={errors.email?.message} optional>
          <Input type="email" autoComplete="off" {...form.register("email")} />
        </Field>
        <Field label="Address" error={errors.address?.message} optional className="md:col-span-2">
          <Textarea rows={2} {...form.register("address")} />
        </Field>
      </div>
      {company && (
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" {...form.register("active")} />
          <span>Active</span>
        </label>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          Save
        </Button>
      </div>
    </form>
  );
}
