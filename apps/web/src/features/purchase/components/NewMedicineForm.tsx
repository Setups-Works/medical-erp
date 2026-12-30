"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { ItemProposal } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select, Skeleton, SuggestInput } from "@marunthagam/ui";
import { itemAddForm, type ItemAddForm } from "@marunthagam/validation";
import { useAddOptions, useCreateItem } from "@/features/catalog/addQueries";
import { NOTHING, choose, formToCreateRequest } from "@/features/catalog/addUtils";
import { searchTerm } from "@/features/catalog/utils";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useMedicineSearch } from "../entryQueries";
import { proposalToForm, type FilledField } from "../onboardUtils";
import type { Chosen } from "./ImportCodeRow";

const RX = [{ value: "UNSET", label: "Not set yet" }, { value: "YES", label: "Yes, needs a prescription" }, { value: "NO", label: "No" }];

/**
 * One bill line as a new medicine (MKT-09): the short form of Add medicine, filled from the AI's proposal. Saving is the
 * person's confirmation; it goes through the ordinary Add medicine endpoint, which also adds a missing manufacturer.
 */
export function NewMedicineForm({ printedName, proposal, onAdded, onCancel }: { printedName: string; proposal: ItemProposal | undefined; onAdded: (c: Chosen) => void; onCancel: () => void }) {
  const [start] = useState(() => proposalToForm(printedName, proposal));
  const options = useAddOptions();
  const create = useCreateItem();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ItemAddForm>({ resolver: zodResolver(itemAddForm), defaultValues: start.values });
  const { errors, dirtyFields } = form.formState;
  // Medicines that start with the same word: the same product is often on the list under another spelling.
  const similar = useMedicineSearch(searchTerm(start.values.name.split(/\s+/)[0] ?? ""));
  const hint = (f: FilledField) => (start.guessed.includes(f) && !dirtyFields[f] ? "Guessed by the AI, not on the bill. Check it on the pack." : undefined);

  if (options.isPending) return <Skeleton className="h-40" />;
  if (options.isError) return <Callout tone="critical">{problemMessage(options.error, "Couldn't load the lists for this form.")}</Callout>;
  const makers = (options.data.manufacturers ?? []).map((m) => m.name ?? "");
  const maker = form.watch("manufacturerName").trim();
  const newMaker = maker !== "" && !makers.some((m) => m.toLowerCase() === maker.toLowerCase());
  const schedules = choose((options.data.schedules ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" })), "Not set yet");

  const submit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const made = await create.mutateAsync(formToCreateRequest(v));
      onAdded({ itemId: made.item?.id ?? "", itemName: made.item?.name ?? v.name });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { CATALOG_SCHEDULE_UNKNOWN: "schedule", CATALOG_PACK_QUANTITY_INVALID: "packQuantity" }));
    }
  });

  return (
    <form noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3 rounded-tile bg-surface-2 p-3" data-testid="onboard-form">
      {(similar.data?.items?.length ?? 0) > 0 && (
        <div className="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-2" data-testid="onboard-similar">
          <span>Already on your list?</span>
          {similar.data?.items?.slice(0, 4).map((i) => <Button key={i.id} type="button" variant="outline" size="sm" onClick={() => onAdded({ itemId: i.id ?? "", itemName: i.name ?? "" })}>{`Use ${i.name}`}</Button>)}
        </div>
      )}
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <Field label="Medicine name" required error={errors.name?.message} hint={hint("name")}><Input autoComplete="off" {...form.register("name")} data-testid="onboard-name" /></Field>
        <Field label="Composition" optional error={errors.composition?.message} hint={hint("composition")}><Input autoComplete="off" {...form.register("composition")} data-testid="onboard-composition" /></Field>
        <Field label="Manufacturer" optional error={errors.manufacturerName?.message} hint={hint("manufacturerName") ?? (newMaker ? "New: added with the medicine." : undefined)}>
          <Controller control={form.control} name="manufacturerName" render={({ field }) => <SuggestInput ref={field.ref} name={field.name} value={field.value} onChange={field.onChange} onBlur={field.onBlur} suggestions={makers} autoComplete="off" />} />
        </Field>
        <Field label="Brand" optional error={errors.brand?.message} hint={hint("brand")}><Input autoComplete="off" {...form.register("brand")} /></Field>
        <Field label="Dosage form" optional error={errors.dosageForm?.message} hint={hint("dosageForm")}>
          <Controller control={form.control} name="dosageForm" render={({ field }) => <SuggestInput ref={field.ref} name={field.name} value={field.value} onChange={field.onChange} onBlur={field.onBlur} suggestions={options.data.dosageForms ?? []} autoComplete="off" />} />
        </Field>
        <Field label="Pack" optional error={errors.packLabel?.message} hint={hint("packLabel")}><Input autoComplete="off" {...form.register("packLabel")} /></Field>
        <Field label="Units in a pack" optional error={errors.packQuantity?.message}><Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register("packQuantity")} /></Field>
        <Field label="HSN code" optional error={errors.hsnCode?.message} hint="GST comes from the HSN code."><Input inputMode="numeric" autoComplete="off" className="font-mono" {...form.register("hsnCode")} data-testid="onboard-hsn" /></Field>
        <Field label="Schedule" optional error={errors.schedule?.message} hint="From the pack. The AI never fills this.">
          <Controller control={form.control} name="schedule" render={({ field }) => <Select value={field.value || NOTHING} onValueChange={(v) => field.onChange(v === NOTHING ? "" : v)} options={schedules} />} />
        </Field>
        <Field label="Needs a prescription" error={errors.rxRequired?.message}>
          <Controller control={form.control} name="rxRequired" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={RX} />} />
        </Field>
      </div>
      {formError && <p role="alert" className="text-[13px] text-critical" data-testid="onboard-error">{formError}</p>}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" size="sm" loading={create.isPending} data-testid="onboard-add">Checked, add this medicine</Button>
        <Button type="button" variant="ghost" size="sm" onClick={onCancel}>Cancel</Button>
      </div>
    </form>
  );
}
