"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type BannedDrug, type BannedDrugOptions } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Textarea } from "@marunthagam/ui";
import { bannedDrugLiftForm, type BannedDrugLiftForm, type BannedDrugLiftValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { BANNED_VERSION_CONFLICT_TEXT, todayIso } from "../bannedDrugs";
import { useLiftBannedDrug } from "../queries";

const FORM_ID = "banned-lift-form";

/**
 * Lift one entry: the confirmation. It says what happens (the entry stays on record as Lifted and stops matching the
 * check; it can't be edited or reopened, a wrong entry is lifted with a note and entered again), then asks for the date
 * and a note. Cancel is the safe way out. Render it only while open.
 */
export function BannedDrugLiftDialog({ entry, options, onClose, onLifted }: { entry: BannedDrug; options?: BannedDrugOptions; onClose: () => void; onLifted: (e: BannedDrug) => void }) {
  const lift = useLiftBannedDrug();
  const today = todayIso();
  const schema = useMemo(() => bannedDrugLiftForm(entry.notifiedOn ?? ""), [entry.notifiedOn]);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<BannedDrugLiftForm, unknown, BannedDrugLiftValues>({ resolver: zodResolver(schema), defaultValues: { liftedOn: today, note: "" } });
  const { errors, isSubmitting } = form.formState;
  const limits = options?.limits;

  const save = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      const lifted = await lift.mutateAsync({ id: entry.id ?? "", version: entry.version ?? 0, body: values });
      onLifted(lifted);
    } catch (e) {
      if (isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "COMPLIANCE_BANNED_ALREADY_LIFTED")) {
        setFormError(e.code === "COMMON_VERSION_CONFLICT" ? BANNED_VERSION_CONFLICT_TEXT : problemMessage(e));
        return;
      }
      const field = isApiError(e) ? e.problem.field : undefined;
      if (field === "liftedOn" || field === "note") {
        form.setError(field, { type: "server", message: problemMessage(e) });
        return;
      }
      setFormError(applyApiError(e, form.setError));
    }
  });

  return (
    <Dialog open onOpenChange={(o) => !o && !isSubmitting && onClose()}>
      <DialogContent
        title="Lift this entry?"
        description={`"${entry.title}" stays on record as Lifted and no longer matches the check. It can't be edited or reopened afterwards. If it was entered by mistake, lift it with a note and enter it again.`}
        footer={
          <>
            <Button variant="outline" onClick={onClose} disabled={isSubmitting} data-testid="banned-lift-cancel">
              Cancel
            </Button>
            <Button type="submit" form={FORM_ID} loading={isSubmitting} data-testid="banned-lift-confirm">
              Lift entry
            </Button>
          </>
        }
        data-testid="banned-lift-dialog"
      >
        <form id={FORM_ID} onSubmit={save} noValidate className="flex flex-col gap-4">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="Lifted on" error={errors.liftedOn?.message} hint="Between the notice date and today." required>
            <Controller control={form.control} name="liftedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={entry.notifiedOn} max={today} />} />
          </Field>
          <Field label="Note" error={errors.note?.message} hint={`Why it was lifted, ${limits?.liftNoteMin ?? 3} to ${limits?.liftNoteMax ?? 200} characters.`} required>
            <Textarea rows={3} autoComplete="off" maxLength={limits?.liftNoteMax} data-testid="banned-lift-note" {...form.register("note")} />
          </Field>
        </form>
      </DialogContent>
    </Dialog>
  );
}
