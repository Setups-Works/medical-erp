"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type Brand, type BrandOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select } from "@marunthagam/ui";
import { brandForm, type BrandForm as BrandFormValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateBrand, useUpdateBrand } from "../queries";
import { NO_COMPANY, brandToForm, emptyBrandForm, formToBrandUpdate, formToNewBrand } from "../utils";

/**
 * Add or edit one brand: name, the company that makes it, the company that sells it, and (when editing) active. Esc
 * cancels. The API's answers show next to the field (name already in the list) or above the form (version conflict).
 */
export function BrandForm({ brand, options, onDone }: { brand?: Brand; options: BrandOptions; onDone: () => void }) {
  const create = useCreateBrand();
  const update = useUpdateBrand();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<BrandFormValues>({ resolver: zodResolver(brandForm), defaultValues: brand ? brandToForm(brand) : emptyBrandForm });
  const { errors, isSubmitting } = form.formState;

  // A brand keeps an inactive company it already has, so that one stays in the list even though it isn't "active".
  const known = new Set((options.manufacturers ?? []).map((m) => m.id));
  const extra = [brand && brand.manufacturerId && !known.has(brand.manufacturerId) ? { value: brand.manufacturerId, label: `${brand.manufacturerName ?? ""} (inactive)` } : null, brand && brand.marketerId && !known.has(brand.marketerId) && brand.marketerId !== brand.manufacturerId ? { value: brand.marketerId, label: `${brand.marketerName ?? ""} (inactive)` } : null].filter((o): o is { value: string; label: string } => o !== null);
  const companies = [{ value: NO_COMPANY, label: "None" }, ...(options.manufacturers ?? []).map((m) => ({ value: m.id ?? "", label: m.name ?? "" })), ...extra];

  // Esc closes the form from anywhere (focus can sit on the Save button or the page after a failed save).
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented && !document.querySelector("[role=listbox]")) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (brand) await update.mutateAsync({ id: brand.id ?? "", body: formToBrandUpdate(v), version: brand.version ?? 0 });
      else await create.mutateAsync(formToNewBrand(v));
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this brand. The list has been refreshed; close this form and try again.");
        return;
      }
      setFormError(applyApiError(e, form.setError, { CATALOG_BRAND_NAME_TAKEN: "name", CATALOG_MANUFACTURER_INACTIVE: "manufacturerId" }));
    }
  });

  return (
    <form
      onSubmit={onSubmit}
      noValidate
      className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]"
      data-testid="brand-form"
    >
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Brand name" error={errors.name?.message} required>
          <Input autoComplete="off" autoFocus {...form.register("name")} />
        </Field>
        <Field label="Made by" error={errors.manufacturerId?.message} optional>
          <Controller control={form.control} name="manufacturerId" render={({ field }) => <Select ref={field.ref} value={field.value || NO_COMPANY} onValueChange={(v) => field.onChange(v === NO_COMPANY ? "" : v)} options={companies} />} />
        </Field>
        <Field label="Sold by" error={errors.marketerId?.message} optional>
          <Controller control={form.control} name="marketerId" render={({ field }) => <Select ref={field.ref} value={field.value || NO_COMPANY} onValueChange={(v) => field.onChange(v === NO_COMPANY ? "" : v)} options={companies} />} />
        </Field>
      </div>
      {brand && (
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
