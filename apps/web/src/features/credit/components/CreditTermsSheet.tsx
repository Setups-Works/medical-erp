"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type CreditListRow } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Sheet, Textarea, formatMoney } from "@marunthagam/ui";
import { CREDIT_DAYS_MAX, CREDIT_REASON_MAX, creditTermsForm, type CreditTermsForm, type CreditTermsValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSetCreditTerms } from "../queries";
import { moneyInput } from "../utils";

type FieldName = keyof CreditTermsForm;
const FIELD_FOR_CODE: Partial<Record<string, FieldName>> = {
  PARTY_CREDIT_LIMIT_INVALID: "creditLimit",
  PARTY_CREDIT_DAYS_INVALID: "creditDays",
  PARTY_CREDIT_OPEN_BILLS_INVALID: "maxOpenBills",
  PARTY_CREDIT_BILL_AGE_INVALID: "maxBillAgeDays",
  PARTY_CREDIT_REASON_INVALID: "reason",
};
const CONFLICT = "Someone else changed this customer just now. The list has been refreshed; close this and try again.";

/**
 * Change one customer's credit limit and credit days (PTY-07). A reason is needed for every change; an empty limit means
 * own limit (the customer group's applies, else no limit: nothing is checked at billing), empty days mean none of their own. Same rules as the API (packages/validation creditLimit.ts).
 * The row's version goes as If-Match. Keyboard: Tab through the fields, Enter saves, Esc closes.
 */
export function CreditTermsSheet({ row, open, onOpenChange }: { row: CreditListRow | null; open: boolean; onOpenChange: (open: boolean) => void }) {
  const save = useSetCreditTerms();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CreditTermsForm, unknown, CreditTermsValues>({ resolver: zodResolver(creditTermsForm), defaultValues: { creditLimit: "", creditDays: "", maxOpenBills: "", maxBillAgeDays: "", reason: "" } });
  const { errors, isSubmitting } = form.formState;
  const reason = form.watch("reason");

  useEffect(() => {
    if (!open || !row) return;
    setFormError(null);
    form.reset({ creditLimit: moneyInput(row.ownCreditLimit), creditDays: row.ownCreditDays == null ? "" : String(row.ownCreditDays), maxOpenBills: row.maxOpenBills == null ? "" : String(row.maxOpenBills), maxBillAgeDays: row.maxBillAgeDays == null ? "" : String(row.maxBillAgeDays), reason: "" });
  }, [open, row, form]);

  const onSubmit = form.handleSubmit(async (v) => {
    if (!row?.id) return;
    setFormError(null);
    try {
      await save.mutateAsync({ id: row.id, version: row.version ?? 0, body: { creditLimit: v.creditLimit, creditDays: v.creditDays === "" ? undefined : Number(v.creditDays), maxOpenBills: v.maxOpenBills === "" ? undefined : Number(v.maxOpenBills), maxBillAgeDays: v.maxBillAgeDays === "" ? undefined : Number(v.maxBillAgeDays), reason: v.reason } });
      onOpenChange(false);
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") setFormError(CONFLICT);
      else setFormError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  return (
    <Sheet open={open} onOpenChange={(o) => !isSubmitting && onOpenChange(o)} title={row ? `Credit terms: ${row.name}` : "Credit terms"} description="The most this customer may owe, and how long they have to pay, and the bill rules.">
      {row && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="credit-terms-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <p className="text-[13px] text-ink-2" data-testid="credit-terms-owes">
            Owes now <span className="font-medium tabular-nums text-ink">{formatMoney(row.outstanding)}</span>
            {row.creditLimit != null && (
              <>
                {" "}
                against a limit of <span className="font-medium tabular-nums text-ink">{formatMoney(row.creditLimit)}</span>
              </>
            )}
            .
          </p>
          {row.groupName && (
            <div className="flex flex-wrap items-center gap-2 text-[13px] text-ink-2" data-testid="credit-terms-group">
              <span>
                Group <span className="font-medium text-ink">{row.groupName}</span>: empty values use the group&rsquo;s terms.
              </span>
              <Button type="button" variant="outline" size="sm" onClick={() => form.reset({ ...form.getValues(), creditLimit: "", creditDays: "", reason: form.getValues("reason") })} data-testid="credit-use-group">
                Use group&rsquo;s terms
              </Button>
            </div>
          )}
          <Field label="Credit limit" error={errors.creditLimit?.message} hint={row.groupName ? "In rupees. Leave empty to use the group's limit." : "In rupees. Leave empty for no limit."} optional>
            <Input inputMode="decimal" autoComplete="off" maxLength={15} className="font-mono" autoFocus {...form.register("creditLimit")} data-testid="credit-limit" />
          </Field>
          <Field label="Credit days" error={errors.creditDays?.message} hint={`0 to ${CREDIT_DAYS_MAX}. Leave empty for ${row.groupName ? "the group's days" : "none"}.`} optional>
            <Input inputMode="numeric" autoComplete="off" maxLength={3} className="font-mono" {...form.register("creditDays")} data-testid="credit-days" />
          </Field>
          <Field label="Most open bills" error={errors.maxOpenBills?.message} hint="A new credit bill stops once this many are unpaid. Leave empty to not check." optional>
            <Input inputMode="numeric" autoComplete="off" maxLength={4} className="font-mono" {...form.register("maxOpenBills")} data-testid="credit-max-bills" />
          </Field>
          <Field label="Oldest bill age in days" error={errors.maxBillAgeDays?.message} hint="A new credit bill stops while an unpaid bill is older than this. Leave empty to not check." optional>
            <Input inputMode="numeric" autoComplete="off" maxLength={4} className="font-mono" {...form.register("maxBillAgeDays")} data-testid="credit-max-age" />
          </Field>
          <Field label="Reason" error={errors.reason?.message} hint={`${reason?.length ?? 0} / ${CREDIT_REASON_MAX}. Kept in the history.`} required>
            <Textarea rows={3} maxLength={CREDIT_REASON_MAX} {...form.register("reason")} data-testid="credit-reason" />
          </Field>
          <div className="flex justify-end gap-2 pt-1">
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={isSubmitting}>
              Cancel
            </Button>
            <Button type="submit" loading={isSubmitting} data-testid="credit-terms-save">
              Save terms
            </Button>
          </div>
        </form>
      )}
    </Sheet>
  );
}
