"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import type { SaltOptions } from "@marunthagam/api-client";
import { Button, Callout, Field, Icon, Input, Select, SuggestInput } from "@marunthagam/ui";
import { MAX_COMPOSITION_LINES, compositionForm, type CompositionForm as CompositionFormValues } from "@marunthagam/validation";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError } from "@/lib/problem";
import { useCreateComposition, useSalts } from "../queries";
import { emptyCompositionForm, emptyLine, formToCompositionRequest, searchTerm } from "../utils";

/** Radix Select can't hold an empty value, so "no unit chosen yet" is this code in the box and "" in the form. */
const NO_UNIT = "NONE";

/** The add form: one row per salt (pick it, strength, unit). Esc cancels; the API's answers show above the rows. */
export function CompositionForm({ units, onDone }: { units: SaltOptions; onDone: () => void }) {
  const create = useCreateComposition();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CompositionFormValues>({ resolver: zodResolver(compositionForm), defaultValues: emptyCompositionForm });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const unitOptions = [{ value: NO_UNIT, label: "Choose" }, ...(units.units ?? []).map((u) => ({ value: u.code ?? "", label: u.label ?? "" }))];

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(formToCompositionRequest(v));
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, {}) ?? null);
    }
  });

  return (
    <form
      onSubmit={onSubmit}
      noValidate
      className="flex flex-col gap-4"
      onKeyDown={(e) => {
        if (e.key === "Escape" && !document.querySelector("[role=listbox]")) {
          e.stopPropagation();
          onDone();
        }
      }}
      data-testid="composition-form"
    >
      {formError && <Callout tone="critical">{formError}</Callout>}
      {errors.lines?.message && <Callout tone="critical">{errors.lines.message}</Callout>}
      {lines.fields.map((f, i) => (
        <div key={f.id} className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]">
          <Field label={`Salt ${i + 1}`} error={errors.lines?.[i]?.saltId?.message}>
            <Controller
              control={form.control}
              name={`lines.${i}.saltName`}
              render={({ field }) => (
                <SaltPicker
                  value={field.value}
                  onPick={(saltId, saltName) => {
                    form.setValue(`lines.${i}.saltId`, saltId, { shouldValidate: form.formState.isSubmitted });
                    field.onChange(saltName);
                  }}
                />
              )}
            />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="Strength" error={errors.lines?.[i]?.strength?.message}>
              <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register(`lines.${i}.strength`)} />
            </Field>
            <Field label="Unit" error={errors.lines?.[i]?.unit?.message}>
              <Controller control={form.control} name={`lines.${i}.unit`} render={({ field }) => <Select ref={field.ref} value={field.value || NO_UNIT} onValueChange={(v) => field.onChange(v === NO_UNIT ? "" : v)} options={unitOptions} />} />
            </Field>
          </div>
          {lines.fields.length > 1 && (
            <Button variant="ghost" size="sm" className="self-start" onClick={() => lines.remove(i)}>
              <Icon name="x" />
              Remove salt {i + 1}
            </Button>
          )}
        </div>
      ))}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Button variant="outline" disabled={lines.fields.length >= MAX_COMPOSITION_LINES} onClick={() => lines.append({ ...emptyLine })}>
          Add another salt
        </Button>
        <div className="flex items-center gap-1">
          <Button variant="ghost" onClick={onDone}>
            Cancel
          </Button>
          <Button type="submit" loading={isSubmitting}>
            Save
          </Button>
        </div>
      </div>
    </form>
  );
}

/**
 * Type to find a salt (2+ letters, active salts only) and pick it from the list. `onPick` gets the salt's id when what
 * is typed is exactly a listed name, and "" otherwise, so a half-typed name can't be saved as a composition.
 */
function SaltPicker({ value, onPick }: { value: string; onPick: (saltId: string, saltName: string) => void }) {
  const q = searchTerm(useDebouncedValue(value, 200));
  const found = useSalts({ q, active: true }, 0, 8);
  const items = q ? (found.data?.items ?? []) : [];

  // The list arrives after the typing: resolve the id once it holds exactly what is typed.
  useEffect(() => {
    const match = items.find((s) => s.name?.toLowerCase() === value.trim().toLowerCase());
    if (match) onPick(match.id ?? "", match.name ?? value);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [found.data, value]);

  return <SuggestInput value={value} onChange={(text) => onPick(items.find((s) => s.name?.toLowerCase() === text.trim().toLowerCase())?.id ?? "", text)} suggestions={items.map((s) => s.name ?? "")} />;
}
