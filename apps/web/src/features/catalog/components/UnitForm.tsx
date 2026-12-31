"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type Unit } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input } from "@marunthagam/ui";
import { unitForm, type UnitForm as UnitFormInput, type UnitValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateUnit, useUpdateUnit } from "../queries";
import { emptyUnitForm, formToNewUnitRequest, formToUnitUpdateRequest, unitToForm } from "../utils";

const API_FIELDS = {
  CATALOG_UNIT_CODE_TAKEN: "code",
  CATALOG_UNIT_NAME_TAKEN: "name",
} as const;

/**
 * Add or edit one unit: code, name, whether quantities may have decimals and (when editing) active. Whether the code or
 * name is free is the API's answer, shown under the field. Esc closes the form.
 */
export function UnitForm({ unit, onDone }: { unit?: Unit; onDone: () => void }) {
  const create = useCreateUnit();
  const update = useUpdateUnit();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<UnitFormInput, unknown, UnitValues>({ resolver: zodResolver(unitForm), defaultValues: unit ? unitToForm(unit) : emptyUnitForm });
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
      if (unit) await update.mutateAsync({ id: unit.id ?? "", body: formToUnitUpdateRequest(v), version: unit.version ?? 0 });
      else await create.mutateAsync(formToNewUnitRequest(v));
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this unit. The list has been refreshed; close this form and try again.");
        return;
      }
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="unit-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 md:grid-cols-2">
        <Field label="Code" error={errors.code?.message} hint="1 to 10 letters or digits, for example STRIP." required>
          <Input autoComplete="off" autoFocus maxLength={10} className="font-mono uppercase" {...form.register("code")} />
        </Field>
        <Field label="Name" error={errors.name?.message} required>
          <Input autoComplete="off" {...form.register("name")} />
        </Field>
      </div>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" {...form.register("allowsDecimal")} />
        <span>Quantities can have decimals (up to 3), for example ml or g</span>
      </label>
      {unit && (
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
