"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type BannedDrugOptions } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Segmented, Textarea } from "@marunthagam/ui";
import { bannedDrugForm, type BannedDrugForm as BannedDrugFormInput, type BannedDrugValues } from "@marunthagam/validation";
import { ItemPicker, type PickedItem } from "@/features/catalog/components/ItemPicker";
import { applyApiError, problemMessage } from "@/lib/problem";
import { BANNED_FIELD_FOR_CODE, bannedFormDefaults, formToBannedRequest, todayIso } from "../bannedDrugs";
import { useRecordBannedDrug } from "../queries";

const FORM_ID = "banned-drug-form";

/**
 * Record one banned or recalled drug from an official notice. The kind is chosen on purpose (nothing is pre-selected), a
 * batch number is asked only for a recall, and the medicine link is optional (without it the entry is a record only:
 * the check at billing needs a linked medicine). The same rules as the API are shown under the fields; the API stays the
 * authority. Ctrl or Cmd + Enter saves, Esc closes. Render it only while open so every opening starts fresh and gets its
 * own Idempotency-Key.
 */
export function BannedDrugForm({ options, onClose }: { options: BannedDrugOptions; onClose: () => void }) {
  const record = useRecordBannedDrug();
  const today = todayIso();
  // One key per open form: a retry returns the entry the first attempt recorded.
  const [key] = useState(() => crypto.randomUUID());
  const [medicine, setMedicine] = useState<PickedItem | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<BannedDrugFormInput, unknown, BannedDrugValues>({ resolver: zodResolver(bannedDrugForm), defaultValues: bannedFormDefaults(today) });
  const { errors, isSubmitting } = form.formState;
  const kind = form.watch("kind");
  const limits = options.limits;
  const kinds = (options.kinds ?? []).map((k) => ({ value: k.code ?? "", label: k.label ?? "" }));

  const save = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      await record.mutateAsync({ body: formToBannedRequest(values), key });
      onClose();
    } catch (e) {
      // Business rules name their field on the problem (COMPLIANCE_BANNED_*); Bean Validation answers with errors[].
      const field = isApiError(e) ? (e.problem.field ?? BANNED_FIELD_FOR_CODE[e.code]) : undefined;
      if (typeof field === "string" && field in bannedFormDefaults()) {
        form.setError(field as keyof BannedDrugFormInput, { type: "server", message: problemMessage(e) });
        return;
      }
      setFormError(applyApiError(e, form.setError));
    }
  });

  return (
    <Dialog open onOpenChange={(o) => !o && !isSubmitting && onClose()}>
      <DialogContent
        title="Add a banned or recalled drug"
        description="Record it from the official notice. This list is for your records and the checks Marunthagam will make later."
        footer={
          <>
            <Button variant="outline" onClick={onClose} disabled={isSubmitting}>
              Cancel
            </Button>
            <Button type="submit" form={FORM_ID} loading={isSubmitting} data-testid="banned-save">
              Save entry
            </Button>
          </>
        }
        data-testid="banned-dialog"
      >
        <form
          id={FORM_ID}
          onSubmit={save}
          noValidate
          className="flex flex-col gap-4"
          onKeyDown={(e) => {
            if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) {
              e.preventDefault();
              void save();
            }
          }}
          data-testid="banned-form"
        >
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="Kind" error={errors.kind?.message} required>
            <Controller control={form.control} name="kind" render={({ field }) => <Segmented value={field.value} onValueChange={field.onChange} options={kinds} />} />
          </Field>
          <Field label="What is banned or recalled" error={errors.title?.message} hint="For example the product or the fixed-dose combination named in the notice." required>
            <Input autoComplete="off" maxLength={limits?.titleMax} data-testid="banned-title" {...form.register("title")} />
          </Field>
          <Field label="Medicine in your list" error={errors.itemId?.message} hint="Optional. Link it so billing can find it later." optional>
            <ItemPicker
              value={medicine}
              onChange={(m) => {
                setMedicine(m);
                form.setValue("itemId", m?.id ?? "", { shouldValidate: form.formState.isSubmitted });
              }}
              includeDiscontinued
              placeholder="Search a medicine"
              testId="banned-medicine"
            />
          </Field>
          {kind === "RECALLED" && (
            <Field label="Batch number" error={errors.batchNo?.message} hint="Leave empty when every batch is recalled." optional>
              <Input autoComplete="off" className="font-mono" maxLength={limits?.batchNoMax} data-testid="banned-batch" {...form.register("batchNo")} />
            </Field>
          )}
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Gazette or notice number" error={errors.referenceNo?.message} required>
              <Input autoComplete="off" maxLength={limits?.referenceNoMax} data-testid="banned-reference" {...form.register("referenceNo")} />
            </Field>
            <Field label="Notice date" error={errors.notifiedOn?.message} hint="Today or an earlier day." required>
              <Controller control={form.control} name="notifiedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={today} />} />
            </Field>
          </div>
          <Field label="Where you read it" error={errors.sourceNote?.message} hint="For example the CDSCO page or the gazette name." optional>
            <Input autoComplete="off" maxLength={limits?.sourceNoteMax} data-testid="banned-source" {...form.register("sourceNote")} />
          </Field>
          <Field label="Reason" error={errors.reason?.message} optional>
            <Textarea rows={2} autoComplete="off" maxLength={limits?.reasonMax} data-testid="banned-reason" {...form.register("reason")} />
          </Field>
        </form>
      </DialogContent>
    </Dialog>
  );
}
