"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { DiscontinuedItem } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Textarea } from "@marunthagam/ui";
import { discontinueForm, type DiscontinueForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { DISCONTINUE_API_FIELDS, VERSION_CONFLICT_TEXT, discontinueFormDefaults, formToDiscontinueRequest, isVersionConflict, reasonCounter, todayIso } from "../discontinued";
import { useItem, useMarkDiscontinued } from "../queries";
import { ItemPicker, type PickedItem } from "./ItemPicker";

const FORM_ID = "discontinue-form";

/**
 * Mark a medicine discontinued, or (with `row`) change the date, reason or replacement of one already marked. The medicine
 * is picked in a search (add) or fixed (edit). The date can't be after today and the reason is 3 to 200 characters
 * (same rules as the API, shown under the field); the replacement is optional. Enter in a field moves on or picks; Ctrl or
 * Cmd + Enter saves; Esc closes. Render it only while open so every opening starts fresh.
 */
export function DiscontinueDialog({ row, onClose }: { row?: DiscontinuedItem; onClose: () => void }) {
  const mark = useMarkDiscontinued();
  const today = todayIso();
  const [medicine, setMedicine] = useState<PickedItem | null>(null);
  const [medicineError, setMedicineError] = useState<string | undefined>();
  const [replacement, setReplacement] = useState<PickedItem | null>(row?.replacement?.id ? { id: row.replacement.id, name: row.replacement.name ?? "" } : null);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<DiscontinueForm>({ resolver: zodResolver(discontinueForm), defaultValues: discontinueFormDefaults(row, today) });
  const { errors, isSubmitting } = form.formState;
  const reason = form.watch("reason");
  const target = row ? { id: row.id ?? "", version: row.version ?? 0 } : null;
  // The list rows carry no version, so a new mark reads the picked medicine's current version before it saves.
  const picked = useItem(row ? "" : (medicine?.id ?? ""));

  const save = form.handleSubmit(async (values) => {
    setFormError(null);
    const id = target?.id ?? medicine?.id;
    if (!id) return;
    const version = target?.version ?? picked.data?.version;
    if (version === undefined) {
      setFormError("Still loading this medicine. Try again in a moment.");
      return;
    }
    try {
      await mark.mutateAsync({ id, body: formToDiscontinueRequest(values), version });
      onClose();
    } catch (e) {
      if (isVersionConflict(e)) {
        setFormError(VERSION_CONFLICT_TEXT);
        return;
      }
      setFormError(applyApiError(e, form.setError, DISCONTINUE_API_FIELDS));
    }
  });

  // The medicine isn't in the Zod schema, so it is checked here, together with the other fields' errors.
  const onSubmit = (e?: React.BaseSyntheticEvent) => {
    if (!row && !medicine) setMedicineError("Choose the medicine.");
    return save(e);
  };

  return (
    <Dialog open onOpenChange={(o) => !o && !isSubmitting && onClose()}>
      <DialogContent
        title={row ? "Change discontinued medicine" : "Mark a medicine discontinued"}
        description="It stays in use and in search with a Discontinued badge. This only records it for now."
        footer={
          <>
            <Button variant="outline" onClick={onClose} disabled={isSubmitting}>
              Cancel
            </Button>
            <Button type="submit" form={FORM_ID} loading={isSubmitting} data-testid="discontinue-save">
              Save
            </Button>
          </>
        }
        data-testid="discontinue-dialog"
        // Start in the first field (the medicine search), not on the close button, so typing begins at once.
        onOpenAutoFocus={(e) => {
          e.preventDefault();
          (e.currentTarget as HTMLElement).querySelector<HTMLElement>(`#${FORM_ID} input, #${FORM_ID} textarea, #${FORM_ID} button`)?.focus();
        }}
      >
        <form
          id={FORM_ID}
          onSubmit={onSubmit}
          noValidate
          className="flex flex-col gap-4"
          onKeyDown={(e) => {
            if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) {
              e.preventDefault();
              void onSubmit();
            }
          }}
        >
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="Medicine" error={medicineError} required>
            {row ? (
              <p className="min-h-9 py-1.5 text-[13.5px] font-medium text-ink" data-testid="discontinue-medicine">
                {row.name}
                {row.code && <span className="ml-2 font-mono text-[12px] font-normal text-ink-3">{row.code}</span>}
              </p>
            ) : (
              <ItemPicker
                value={medicine}
                onChange={(m) => {
                  setMedicine(m);
                  setMedicineError(undefined);
                  // A replacement can't be the medicine itself.
                  if (m && replacement?.id === m.id) {
                    setReplacement(null);
                    form.setValue("replacementItemId", "");
                  }
                }}
                testId="discontinue-medicine"
              />
            )}
          </Field>
          <Field label="Discontinued on" error={errors.discontinuedAt?.message} hint="Today or an earlier day." required>
            <Controller control={form.control} name="discontinuedAt" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={today} />} />
          </Field>
          <Field label="Reason" error={errors.reason?.message} hint={reasonCounter(reason)} required>
            <Textarea rows={3} autoComplete="off" data-testid="discontinue-reason" {...form.register("reason")} />
          </Field>
          <Field label="Replacement (optional)" error={errors.replacementItemId?.message} hint="Another active medicine that is not discontinued.">
            <ItemPicker
              value={replacement}
              onChange={(m) => {
                setReplacement(m);
                form.setValue("replacementItemId", m?.id ?? "", { shouldValidate: form.formState.isSubmitted });
              }}
              excludeId={row?.id ?? medicine?.id}
              placeholder="Search a replacement"
              testId="discontinue-replacement"
            />
          </Field>
        </form>
      </DialogContent>
    </Dialog>
  );
}
