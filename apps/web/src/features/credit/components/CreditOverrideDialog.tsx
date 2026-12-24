"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { CreditListLimits, CreditListRow } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Input, Select, Textarea, formatInstantInZone, formatMoney } from "@marunthagam/ui";
import { CREDIT_REASON_MAX, creditOverrideForm, type CreditOverrideForm, type CreditOverrideValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useGrantCreditOverride, useRevokeCreditOverride } from "../queries";
import { OVERRIDE_NOTE, hourChoices } from "../utils";

const ZONE = "Asia/Kolkata";
type FieldName = keyof CreditOverrideForm;
const FIELD_FOR_CODE: Partial<Record<string, FieldName>> = {
  PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID: "amount",
  PARTY_CREDIT_OVERRIDE_UNTIL_INVALID: "hours",
  PARTY_CREDIT_REASON_INVALID: "reason",
};

/**
 * Override approval (PTY-07): lets ONE bill of up to an amount go above this customer's limit until a time. Needs
 * credit.override.grant (the screen only offers it then; the API checks every call). One override at a time: while one
 * is in force the dialog shows it with "Take it back". Valid-until is worked out from the hours chosen here and checked
 * on the server's clock. It never lifts any rule except the credit limit.
 */
export function CreditOverrideDialog({ row, limits, open, onOpenChange }: { row: CreditListRow | null; limits: CreditListLimits | undefined; open: boolean; onOpenChange: (open: boolean) => void }) {
  const grant = useGrantCreditOverride();
  const revoke = useRevokeCreditOverride();
  const [formError, setFormError] = useState<string | null>(null);
  const choices = hourChoices(limits?.overrideMaxHours);
  const defaultHours = (choices.find((c) => c.value === "4") ?? choices[0])?.value ?? "1";
  const form = useForm<CreditOverrideForm, unknown, CreditOverrideValues>({ resolver: zodResolver(creditOverrideForm), defaultValues: { amount: "", hours: defaultHours, reason: "" } });
  const { errors, isSubmitting } = form.formState;
  const reason = form.watch("reason");
  const live = row?.override;

  useEffect(() => {
    if (!open) return;
    setFormError(null);
    form.reset({ amount: "", hours: defaultHours, reason: "" });
  }, [open, form, defaultHours]);

  const onSubmit = form.handleSubmit(async (v) => {
    if (!row?.id) return;
    setFormError(null);
    try {
      await grant.mutateAsync({ id: row.id, body: { amount: v.amount, validUntil: new Date(Date.now() + Number(v.hours) * 3_600_000).toISOString(), reason: v.reason } });
      onOpenChange(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  const takeBack = async () => {
    if (!row?.id || !live?.id) return;
    setFormError(null);
    try {
      await revoke.mutateAsync({ id: row.id, overrideId: live.id });
      onOpenChange(false);
    } catch (e) {
      setFormError(problemMessage(e, "Couldn't take the override back."));
    }
  };

  return (
    <Dialog open={open} onOpenChange={(o) => !isSubmitting && onOpenChange(o)}>
      <DialogContent
        title={row ? `Allow a bill above the limit: ${row.name}` : "Override"}
        description={OVERRIDE_NOTE}
        footer={
          live ? (
            <>
              <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
                Close
              </Button>
              <Button type="button" variant="outline" onClick={() => void takeBack()} loading={revoke.isPending} data-testid="override-revoke">
                Take it back
              </Button>
            </>
          ) : (
            <>
              <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={isSubmitting}>
                Cancel
              </Button>
              <Button type="submit" form="override-form" loading={isSubmitting} data-testid="override-save">
                Allow one bill
              </Button>
            </>
          )
        }
      >
        {formError && <Callout tone="critical">{formError}</Callout>}
        {live ? (
          <p className="text-[13.5px] text-ink-2" data-testid="override-current">
            One bill of up to <span className="font-medium tabular-nums text-ink">{formatMoney(live.amount)}</span> may go above the limit until {formatInstantInZone(live.validUntil, ZONE)}. Reason: {live.reason}
          </p>
        ) : (
          <form id="override-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="override-form">
            <p className="text-[13px] text-ink-2">
              Owes now <span className="font-medium tabular-nums text-ink">{formatMoney(row?.outstanding)}</span>, limit <span className="font-medium tabular-nums text-ink">{formatMoney(row?.creditLimit)}</span>.
            </p>
            <Field label="Bill value allowed" error={errors.amount?.message} hint="The biggest bill this override covers, in rupees." required>
              <Input inputMode="decimal" autoComplete="off" maxLength={15} className="font-mono" autoFocus {...form.register("amount")} data-testid="override-amount" />
            </Field>
            <Field label="Valid for" error={errors.hours?.message} required>
              <Controller control={form.control} name="hours" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={choices} />} />
            </Field>
            <Field label="Reason" error={errors.reason?.message} hint={`${reason?.length ?? 0} / ${CREDIT_REASON_MAX}. Kept in the history.`} required>
              <Textarea rows={3} maxLength={CREDIT_REASON_MAX} {...form.register("reason")} data-testid="override-reason" />
            </Field>
          </form>
        )}
      </DialogContent>
    </Dialog>
  );
}
