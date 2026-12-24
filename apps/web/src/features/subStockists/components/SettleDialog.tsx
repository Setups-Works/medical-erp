"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { SubStockist } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Textarea, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { subStockistSettleForm, SUB_NOTES_MAX, SUB_REFERENCE_MAX, type SubStockistSettleValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSettle, useSettlementPreview } from "../queries";

const FIELD_FOR_CODE = {
  SUBSTOCKIST_PERIOD_INVALID: "from",
  SUBSTOCKIST_CREDIT_REQUIRED: "creditNoteNo",
  SUBSTOCKIST_CREDIT_DATE_INVALID: "creditNoteDate",
} as const;

/** Settle a period: the commission on their sales, with the credit note that paid it. Claims are shown as already credited. */
export function SettleDialog({ subStockist, onClose }: { subStockist: SubStockist; onClose: () => void }) {
  const id = subStockist.id ?? "";
  const today = isoDateInZone("Asia/Kolkata");
  const monthStart = `${today.slice(0, 7)}-01`;
  const start = subStockist.startDate ?? monthStart;
  const settle = useSettle(id);
  const [idempotencyKey] = useState(() => crypto.randomUUID());
  const [error, setError] = useState<string | null>(null);
  const form = useForm<SubStockistSettleValues>({
    resolver: zodResolver(subStockistSettleForm),
    defaultValues: { from: start > monthStart ? start : monthStart, to: today, creditNoteNo: "", creditNoteDate: "", notes: "" },
  });
  const errors = form.formState.errors;
  const [from, to] = form.watch(["from", "to"]);
  const preview = useSettlementPreview(id, from, to);
  const p = preview.data;

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await settle.mutateAsync({ body: { ...v, creditNoteDate: v.creditNoteDate || undefined }, idempotencyKey });
      toast.success("Period settled.");
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  return (
    <Dialog open onOpenChange={(o) => !o && !settle.isPending && onClose()}>
      <DialogContent
        title="Settle a period"
        description="Records the figures. The credit note itself is passed in your books."
        footer={
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={settle.isPending}>
              Cancel
            </Button>
            <Button type="submit" form="substockist-settle-form" loading={settle.isPending} disabled={!p || (p.openClaims ?? 0) > 0} data-testid="substockist-settle-save">
              Settle
            </Button>
          </>
        }
      >
        <form id="substockist-settle-form" noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
          {error && <Callout tone="critical">{error}</Callout>}
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="First day" error={errors.from?.message} required>
              <Controller control={form.control} name="from" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={start} max={today} placeholder="Pick a date" />} />
            </Field>
            <Field label="Last day" error={errors.to?.message} required>
              <Controller control={form.control} name="to" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={from || start} max={today} placeholder="Pick a date" />} />
            </Field>
          </div>
          {preview.isError && <Callout tone="critical">{problemMessage(preview.error, "Couldn't work out the figures.")}</Callout>}
          {p && (
            <dl className="grid grid-cols-2 gap-1 text-[13.5px] tabular-nums" data-testid="substockist-preview">
              <dt className="text-ink-3">Their sales</dt>
              <dd className="text-right text-ink">{formatMoney(p.secondaryValue)}</dd>
              <dt className="text-ink-3">Commission at {p.commissionPercent}%</dt>
              <dd className="text-right font-medium text-ink">{formatMoney(p.commissionAmount)}</dd>
              <dt className="text-ink-3">Claims already credited ({p.claimsCount})</dt>
              <dd className="text-right text-ink">{formatMoney(p.claimsCredited)}</dd>
            </dl>
          )}
          {p && (p.openClaims ?? 0) > 0 && <Callout tone="warning">Answer the {p.openClaims} open claim(s) of this period first.</Callout>}
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Credit note number" error={errors.creditNoteNo?.message} hint="Needed when there is commission to pay.">
              <Input maxLength={SUB_REFERENCE_MAX} {...form.register("creditNoteNo")} data-testid="substockist-credit-no" />
            </Field>
            <Field label="Credit note date" error={errors.creditNoteDate?.message}>
              <Controller control={form.control} name="creditNoteDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={today} placeholder="Pick a date" />} />
            </Field>
          </div>
          <Field label="Notes" error={errors.notes?.message} optional>
            <Textarea rows={2} maxLength={SUB_NOTES_MAX} {...form.register("notes")} />
          </Field>
        </form>
      </DialogContent>
    </Dialog>
  );
}
