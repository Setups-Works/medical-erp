"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useMemo, useState } from "react";
import { Controller, useFieldArray, useForm, type Control, type FieldPath } from "react-hook-form";
import type { Bundle } from "@marunthagam/api-client";
import { Button, Callout, Field, Icon, Input } from "@marunthagam/ui";
import { bundleForm, type BundleForm as BundleFormInput, type BundleValues } from "@marunthagam/validation";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError } from "@/lib/problem";
import { BUNDLE_VERSION_CONFLICT, bundleErrorTarget, bundleToForm, emptyBundleForm, emptyComponent, formToCreateRequest, formToUpdateRequest, isVersionConflict } from "../bundles";
import { useCreateBundle, useUpdateBundle } from "../bundleQueries";
import { ItemPicker } from "./ItemPicker";

type Limits = { minComponents: number; maxComponents: number };

/**
 * Add or edit one bundle: name, optional code and barcode, and the component rows (a medicine from the picker and a
 * quantity each). The row limits come from the server's configuration. A taken name, code or barcode, or a medicine that is
 * no longer usable, is the API's answer and shows under its field. An active bundle's components may be edited.
 * New bundles send one Idempotency-Key per open form. Esc closes the drawer.
 */
export function BundleForm({ bundle, limits, onDone, onCancel }: { bundle?: Bundle; limits: Limits; onDone: (saved: Bundle) => void; onCancel: () => void }) {
  const create = useCreateBundle();
  const update = useUpdateBundle();
  const idem = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const schema = useMemo(() => bundleForm(limits), [limits]);
  const form = useForm<BundleFormInput, unknown, BundleValues>({
    resolver: zodResolver(schema),
    defaultValues: bundle ? bundleToForm(bundle) : emptyBundleForm(limits.minComponents),
  });
  const rows = useFieldArray({ control: form.control, name: "components" });
  const { errors, isSubmitting } = form.formState;
  const nameLength = form.watch("name").length;
  const rowsError = errors.components?.message ?? errors.components?.root?.message;

  useEffect(() => form.setFocus("name"), [form]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (bundle) {
        const saved = await update.mutateAsync({ id: bundle.id ?? "", body: formToUpdateRequest(v, bundle.active ?? true), version: bundle.version ?? 0 });
        onDone(saved);
      } else {
        const saved = await create.mutateAsync({ body: formToCreateRequest(v), idempotencyKey: idem.get() });
        idem.reset();
        onDone(saved);
      }
    } catch (e) {
      if (isVersionConflict(e)) {
        setFormError(BUNDLE_VERSION_CONFLICT);
        return;
      }
      const target = bundleErrorTarget(e);
      if (target) {
        // A problem on the list of rows as a whole (too few, too many) has no input: it is shown above the rows.
        form.setError(target.path as FieldPath<BundleFormInput>, { type: "server", message: target.message });
        return;
      }
      setFormError(applyApiError(e, form.setError, {}));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="bundle-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Name" error={errors.name?.message} hint={`${nameLength} of 200`} required>
        <Input autoComplete="off" maxLength={200} {...form.register("name")} />
      </Field>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Code" error={errors.code?.message} hint="Optional. Letters, digits, dots, hyphens, slashes." optional>
          <Input autoComplete="off" maxLength={30} className="font-mono" {...form.register("code")} />
        </Field>
        <Field label="Barcode" error={errors.barcode?.message} hint="Optional. Scan or type it." optional>
          <Input autoComplete="off" maxLength={48} className="font-mono" {...form.register("barcode")} />
        </Field>
      </div>

      <fieldset className="flex flex-col gap-2" data-testid="bundle-components">
        <legend className="mb-1 text-[13.5px] font-medium text-ink">
          Medicines in this bundle <span className="font-normal text-ink-3">({limits.minComponents} to {limits.maxComponents}, each once)</span>
        </legend>
        {rows.fields.map((row, i) => (
          <div key={row.id} className="flex flex-col gap-2 rounded-ctl p-3 shadow-[inset_0_0_0_1px_var(--line)] sm:flex-row sm:items-start" data-testid="bundle-row">
            <div className="min-w-0 flex-1">
              <Field label={<span className="text-[12.5px]">Medicine {i + 1}</span>} error={errors.components?.[i]?.itemId?.message} required>
                <ComponentPicker control={form.control} index={i} />
              </Field>
            </div>
            <div className="flex items-start gap-2">
              <Field label={<span className="text-[12.5px]">Quantity</span>} error={errors.components?.[i]?.qty?.message} required className="w-28">
                <Input inputMode="decimal" autoComplete="off" className="tabular-nums" aria-label={`Quantity of medicine ${i + 1}`} {...form.register(`components.${i}.qty`)} />
              </Field>
              <Button
                variant="ghost"
                size="sm"
                className="mt-6"
                onClick={() => rows.remove(i)}
                disabled={rows.fields.length <= 1}
                aria-label={`Remove medicine ${i + 1}`}
              >
                <Icon name="trash" />
              </Button>
            </div>
          </div>
        ))}
        {rowsError && (
          <p className="text-[12.5px] text-critical" role="alert" data-testid="bundle-components-error">
            {rowsError}
          </p>
        )}
        <div>
          <Button variant="outline" size="sm" onClick={() => rows.append({ ...emptyComponent })} disabled={rows.fields.length >= limits.maxComponents} data-testid="bundle-add-row">
            Add another medicine
          </Button>
        </div>
      </fieldset>

      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onCancel}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="bundle-save">
          Save
        </Button>
      </div>
    </form>
  );
}

/**
 * The medicine of one row. It is the direct child of its Field, so the Field's id and aria props reach the picker (a
 * Controller in between would swallow them).
 */
function ComponentPicker({ control, index, ...aria }: { control: Control<BundleFormInput, unknown, BundleValues>; index: number; id?: string; "aria-invalid"?: boolean; "aria-describedby"?: string; "aria-required"?: boolean }) {
  return (
    <Controller
      control={control}
      name={`components.${index}`}
      render={({ field }) => (
        <ItemPicker
          {...aria}
          value={field.value.itemId ? { id: field.value.itemId, name: field.value.itemName } : null}
          onChange={(p) => field.onChange({ ...field.value, itemId: p?.id ?? "", itemName: p?.name ?? "" })}
          testId={`bundle-item-${index}`}
        />
      )}
    />
  );
}
