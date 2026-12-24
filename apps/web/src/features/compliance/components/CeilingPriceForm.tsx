"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { Button, Callout, DatePicker, Field, Input, Textarea } from "@marunthagam/ui";
import { CEILING_NOTE_MAX, ceilingPriceForm, type CeilingPriceForm as CeilingFormInput, type CeilingPriceValues } from "@marunthagam/validation";
import { ItemPicker, type PickedItem } from "@/features/catalog/components/ItemPicker";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError, problemMessage } from "@/lib/problem";
import { isApiError } from "@marunthagam/api-client";
import { useCreateCeilingPrice } from "../queries";
import { emptyCeilingForm, formToCeilingRequest } from "../utils";

/**
 * Record one ceiling price copied from an NPPA notification: the medicine, the price per pack (excluding GST), when it
 * starts, and the notification's number and date. One Idempotency-Key per open form. The API answers for overlaps, the
 * limits and the date window (COMPLIANCE_CEILING_*); each shows under its own field.
 */
export function CeilingPriceForm({ onDone }: { onDone: () => void }) {
  const create = useCreateCeilingPrice();
  const idem = useIdempotencyKey();
  const [medicine, setMedicine] = useState<PickedItem | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CeilingFormInput, unknown, CeilingPriceValues>({ resolver: zodResolver(ceilingPriceForm), defaultValues: emptyCeilingForm });
  const { errors, isSubmitting } = form.formState;
  const note = form.watch("note");

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync({ body: formToCeilingRequest(v), idempotencyKey: idem.get() });
      idem.reset();
      onDone();
    } catch (e) {
      if (isApiError(e) && e.status < 500 && e.code !== "NETWORK_ERROR") idem.reset();
      // Business rules name their field on the problem (COMPLIANCE_CEILING_*); Bean Validation answers with errors[].
      const field = isApiError(e) ? e.problem.field : undefined;
      if (typeof field === "string") {
        form.setError(field as keyof CeilingFormInput, { type: "server", message: problemMessage(e) });
        return;
      }
      setFormError(applyApiError(e, form.setError));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="ceiling-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Callout tone="info">Copy the price from the NPPA notification. Marunthagam does not supply it.</Callout>
      <Field label="Medicine" error={errors.itemId?.message} required>
        <ItemPicker
          value={medicine}
          onChange={(m) => {
            setMedicine(m);
            form.setValue("itemId", m?.id ?? "", { shouldValidate: form.formState.isSubmitted });
          }}
          testId="ceiling-medicine"
        />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Ceiling price" error={errors.ceilingPrice?.message} hint="Per pack, excluding GST." required>
          <Input inputMode="decimal" autoComplete="off" className="font-mono" data-testid="ceiling-price" {...form.register("ceilingPrice")} />
        </Field>
        <Field label="Applies from" error={errors.validFrom?.message} required>
          <Controller control={form.control} name="validFrom" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} />} />
        </Field>
        <Field label="Notification number" error={errors.notificationNo?.message} required>
          <Input autoComplete="off" data-testid="ceiling-notification-no" {...form.register("notificationNo")} />
        </Field>
        <Field label="Notification date" error={errors.notificationDate?.message} required>
          <Controller control={form.control} name="notificationDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} />} />
        </Field>
      </div>
      <Field label="Note" error={errors.note?.message} hint={`${note.length} of ${CEILING_NOTE_MAX}`} optional>
        <Textarea rows={2} autoComplete="off" {...form.register("note")} />
      </Field>
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="ceiling-save">
          Save entry
        </Button>
      </div>
    </form>
  );
}
