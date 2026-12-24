"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { IncomeTaxOverview } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input } from "@marunthagam/ui";
import { CHALLAN_MAX, taxPaymentForm, type TaxPaymentValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useAddTaxPayment } from "../queries";

const FORM = "tax-payment-form";
type Props = { open: boolean; onClose: () => void; t: IncomeTaxOverview };

export function PaymentDialog({ open, onClose, t }: Props) {
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      {open && <Content onClose={onClose} t={t} />}
    </Dialog>
  );
}

function Content({ onClose, t }: Omit<Props, "open">) {
  const add = useAddTaxPayment();
  // Kept while the dialog is open, so a retry after a lost answer is the same payment.
  const [id] = useState(() => crypto.randomUUID());
  const [error, setError] = useState<string | null>(null);
  const last = (t.today ?? "") < (t.yearEnd ?? "") ? t.today : t.yearEnd;
  const form = useForm<TaxPaymentValues>({ resolver: zodResolver(taxPaymentForm), defaultValues: { paidOn: last ?? "", amount: "", challanNo: "" } });
  const { errors } = form.formState;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await add.mutateAsync({ id, pan: t.pan ?? "", taxYear: t.taxYear ?? 0, paidOn: v.paidOn, amount: v.amount, challanNo: v.challanNo || undefined });
      toast.success("Payment recorded.");
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, {}));
    }
  });
  return (
    <DialogContent
      title="Record advance tax paid"
      description="A payment you already made to the government."
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={add.isPending}>
            Cancel
          </Button>
          <Button type="submit" form={FORM} loading={add.isPending} data-testid="tax-pay-save">
            Record
          </Button>
        </>
      }
    >
      <form id={FORM} noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Paid on" error={errors.paidOn?.message} required>
          <Controller control={form.control} name="paidOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={t.yearStart} max={last} />} />
        </Field>
        <Field label="Amount" error={errors.amount?.message} required>
          <Input inputMode="decimal" {...form.register("amount")} data-testid="tax-pay-amount" />
        </Field>
        <Field label="Challan number" error={errors.challanNo?.message} optional>
          <Input maxLength={CHALLAN_MAX} {...form.register("challanNo")} data-testid="tax-pay-challan" />
        </Field>
      </form>
    </DialogContent>
  );
}
