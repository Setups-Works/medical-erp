"use client";

import { useFieldArray, type UseFormReturn } from "react-hook-form";
import { Button, Field, Input } from "@marunthagam/ui";
import { TARGET_MAX_SLABS, type SalesTargetValues } from "@marunthagam/validation";

/** The incentive slabs of a target: from how many percent of the target, and what it pays. */
export function SlabFields({ form }: { form: UseFormReturn<SalesTargetValues> }) {
  const slabs = useFieldArray({ control: form.control, name: "slabs" });
  const fixed = form.watch("incentiveType") === "FIXED";
  const errors = form.formState.errors.slabs;
  const message = errors?.root?.message ?? errors?.message;
  return (
    <div className="flex flex-col gap-2" role="group" aria-label="Incentive slabs" data-testid="target-slabs">
      {slabs.fields.map((row, i) => (
        <div key={row.id} className="grid grid-cols-[1fr_1fr_auto] items-start gap-2">
          <Field label="From % of target" error={errors?.[i]?.fromPercent?.message} required>
            <Input inputMode="decimal" autoComplete="off" maxLength={7} className="font-mono" {...form.register(`slabs.${i}.fromPercent`)} data-testid={`target-slab-from-${i}`} />
          </Field>
          <Field label={fixed ? "Pays (₹)" : "Pays (%)"} error={errors?.[i]?.reward?.message} required>
            <Input inputMode="decimal" autoComplete="off" maxLength={13} className="font-mono" {...form.register(`slabs.${i}.reward`)} data-testid={`target-slab-reward-${i}`} />
          </Field>
          <Button type="button" variant="ghost" size="sm" className="mt-6" onClick={() => slabs.remove(i)} aria-label={`Remove slab ${i + 1}`}>
            Remove
          </Button>
        </div>
      ))}
      {message && (
        <p role="alert" className="text-[12.5px] text-critical">
          {message}
        </p>
      )}
      {slabs.fields.length < TARGET_MAX_SLABS && (
        <Button type="button" variant="outline" size="sm" className="self-start" onClick={() => slabs.append({ fromPercent: "", reward: "" })} data-testid="target-slab-add">
          Add slab
        </Button>
      )}
    </div>
  );
}
