"use client";

import { useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { IndentDetail, IndentOptions } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Icon, Input, Select, Textarea } from "@marunthagam/ui";
import { indentFormFor, type IndentForm, type IndentValues } from "@marunthagam/validation";
import { ItemPicker } from "@/features/catalog/components/ItemPicker";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCreateIndent, useIndentSuggestions, useUpdateIndent } from "../queries";
import { branchOptions, newKey } from "../utils";

const API_FIELDS = { PURCHASE_INDENT_NEEDED_BY_INVALID: "neededBy", PURCHASE_INDENT_BRANCH_INVALID: "branchId", PURCHASE_INDENT_NOTES_INVALID: "notes" } as const;

/**
 * Raise a new indent, or change a draft (PUR-20). The outlet picks medicines and quantities by hand or fills the list from its
 * min / max levels (what it lacks, less what it already asked for). Saved as a draft; the person then submits it to head office.
 * Quantity is a string and is checked by the same rule as the API.
 */
export function IndentFormSheet({ options, indent, onDone }: { options: IndentOptions | undefined; indent?: IndentDetail; onDone: (saved: IndentDetail) => void }) {
  const branches = options?.branches ?? [];
  const only = branches.length === 1 ? branches[0]?.id : undefined;
  const schema = indentFormFor({ maxLines: options?.maxLines, branchRequired: branches.length > 1 });
  const [key] = useState(newKey);
  const [formError, setFormError] = useState<string | null>(null);
  const create = useCreateIndent();
  const update = useUpdateIndent(indent?.id ?? "");
  const form = useForm<IndentForm, unknown, IndentValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      branchId: indent?.branchId ?? only ?? "",
      neededBy: indent?.neededBy ?? "",
      notes: indent?.notes ?? "",
      source: (indent?.source as "MANUAL" | "MIN_MAX" | undefined) ?? "MANUAL",
      lines: (indent?.lines ?? []).map((l) => ({ itemId: l.itemId ?? "", itemName: l.itemName, qty: l.qty ?? "" })),
    },
  });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const branchId = form.watch("branchId") || only || "";
  const [wantSuggestions, setWantSuggestions] = useState(false);
  const suggestions = useIndentSuggestions(branchId, wantSuggestions && Boolean(branchId));
  const { errors, isSubmitting } = form.formState;

  const fill = () => {
    if (!branchId) {
      form.setError("branchId", { message: "Choose the outlet first." });
      return;
    }
    setWantSuggestions(true);
    void suggestions.refetch().then((r) => {
      if (r.isError) {
        setFormError(problemMessage(r.error, "Couldn’t read the min / max levels."));
        return;
      }
      const items = r.data?.items ?? [];
      if (items.length === 0) {
        toast.message("Nothing is below its minimum level, or it is already on an open indent.");
        return;
      }
      const have = new Set(form.getValues("lines").map((l) => l.itemId));
      items.filter((s) => s.itemId && !have.has(s.itemId)).forEach((s) => lines.append({ itemId: s.itemId ?? "", itemName: s.itemName, qty: s.qty ?? "" }));
      form.setValue("source", "MIN_MAX");
      if (r.data?.cutShort) toast.message("The list was cut short. Add the rest by hand or raise another indent.");
    });
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    const body = { branchId: v.branchId || only, neededBy: v.neededBy, notes: v.notes, source: v.source, lines: v.lines.map((l) => ({ itemId: l.itemId, qty: l.qty })) };
    try {
      const saved = indent ? await update.mutateAsync({ body, version: indent.version ?? 0 }) : await create.mutateAsync({ body, key });
      toast.success(indent ? "Indent changed." : "Indent saved as a draft.");
      onDone(saved);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS) ?? problemMessage(e, "Couldn’t save the indent."));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="indent-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 sm:grid-cols-2">
        {branches.length > 1 && (
          <Field label="Outlet" error={errors.branchId?.message}>
            <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value ?? ""} onValueChange={field.onChange} options={branchOptions(branches, false)} placeholder="Choose the outlet" disabled={Boolean(indent)} data-testid="indent-branch" />} />
          </Field>
        )}
        <Field label="Needed by" hint="Optional." error={errors.neededBy?.message}>
          <Controller control={form.control} name="neededBy" render={({ field }) => <DatePicker ref={field.ref} value={field.value ?? ""} onChange={field.onChange} placeholder="No date" />} />
        </Field>
      </div>
      <Field label="Notes" hint="Optional." error={errors.notes?.message}>
        <Textarea rows={2} maxLength={options?.notesMaxLength ?? 300} {...form.register("notes")} data-testid="indent-notes" />
      </Field>
      <section className="flex flex-col gap-2" aria-labelledby="indent-lines-heading">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 id="indent-lines-heading" className="text-[13.5px] font-medium text-ink">Medicines</h3>
          <Button type="button" variant="outline" size="sm" onClick={fill} loading={suggestions.isFetching} data-testid="indent-fill-minmax">
            Fill from min / max
          </Button>
        </div>
        {typeof errors.lines?.message === "string" && <p role="alert" className="text-[12.5px] text-critical">{errors.lines.message}</p>}
        <ul className="flex flex-col gap-2" data-testid="indent-lines">
          {lines.fields.map((f, i) => (
            <li key={f.id} className="grid grid-cols-[minmax(0,1fr)_7rem_2.5rem] items-start gap-2" data-testid="indent-line">
              <Field label={i === 0 ? "Medicine" : undefined} error={errors.lines?.[i]?.itemId?.message}>
                <Controller
                  control={form.control}
                  name={`lines.${i}.itemId`}
                  render={({ field }) => (
                    <ItemPicker
                      value={field.value ? { id: field.value, name: form.getValues(`lines.${i}.itemName`) ?? "" } : null}
                      onChange={(p) => {
                        field.onChange(p?.id ?? "");
                        form.setValue(`lines.${i}.itemName`, p?.name ?? "");
                      }}
                      testId={`indent-item-${i}`}
                    />
                  )}
                />
              </Field>
              <Field label={i === 0 ? "Quantity" : undefined} error={errors.lines?.[i]?.qty?.message}>
                <Input inputMode="decimal" className="text-right tabular-nums" {...form.register(`lines.${i}.qty`)} data-testid={`indent-qty-${i}`} />
              </Field>
              <Button type="button" variant="ghost" size="icon" className={i === 0 ? "mt-6" : ""} onClick={() => lines.remove(i)} aria-label="Remove this medicine">
                <Icon name="x" />
              </Button>
            </li>
          ))}
        </ul>
        <div>
          <Button type="button" variant="outline" size="sm" onClick={() => lines.append({ itemId: "", itemName: "", qty: "" })} data-testid="indent-add-line">
            Add a medicine
          </Button>
        </div>
      </section>
      <div className="flex justify-end gap-2">
        <Button type="submit" loading={isSubmitting} data-testid="indent-save">
          {indent ? "Save changes" : "Save as draft"}
        </Button>
      </div>
    </form>
  );
}
