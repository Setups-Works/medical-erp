"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useRef, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { GiftVoucherOptions } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Select, isoDateInZone } from "@marunthagam/ui";
import { giftVoucherForm, type GiftVoucherValues } from "@marunthagam/validation";
import { PosCustomerPicker } from "@/features/pos/components/PosCustomerPicker";
import { applyApiError } from "@/lib/problem";
import { useSellVoucher } from "../queries";
import { BUSINESS_ZONE } from "../utils";

const FIELD_FOR_CODE: Partial<Record<string, keyof GiftVoucherValues>> = {
  SALES_VOUCHER_VALUE_INVALID: "value",
  SALES_VOUCHER_TENDER_INVALID: "tender",
  SALES_VOUCHER_BRANCH_INVALID: "branchId",
  SALES_VOUCHER_EXPIRY_INVALID: "expiresOn",
};

type Props = { options: GiftVoucherOptions; onClose: () => void; onSold: (id: string) => void };

/** Sell a voucher. The id is made once per dialog, so pressing Save again after a lost answer sells one voucher. */
export function SellVoucherDialog({ options, onClose, onSold }: Props) {
  const sell = useSellVoucher();
  const id = useRef(crypto.randomUUID());
  const today = isoDateInZone(BUSINESS_ZONE);
  const [party, setParty] = useState<string | undefined>();
  const [formError, setFormError] = useState<string | null>(null);
  const choices = (list: GiftVoucherOptions["branches"]) => (list ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }));
  const form = useForm<GiftVoucherValues>({
    resolver: zodResolver(giftVoucherForm(options.maxValue ?? "0", today)),
    defaultValues: { branchId: options.branches?.[0]?.code ?? "", value: "", tender: options.tenders?.[0]?.code ?? "", reference: "", recipient: "", expiresOn: options.expiresOn ?? "" },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await sell.mutateAsync({ ...v, id: id.current, partyId: party, reference: v.reference || undefined, recipient: v.recipient || undefined });
      onSold(id.current);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  return (
    <Dialog open onOpenChange={(o) => !o && !isSubmitting && onClose()}>
      <DialogContent
        title="Sell gift voucher"
        description="Take the money now; the customer pays bills with the code. No GST is charged here, the bills carry it."
        footer={
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>Cancel</Button>
            <Button type="submit" form="voucher-form" loading={isSubmitting} data-testid="voucher-save">Sell voucher</Button>
          </>
        }
      >
        <form id="voucher-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="voucher-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Value (₹)" error={errors.value?.message} hint={`Up to ${options.maxValue}.`} required>
              <Input inputMode="decimal" autoComplete="off" maxLength={12} className="tabular-nums" {...form.register("value")} data-testid="voucher-value" />
            </Field>
            <Field label="Last day" error={errors.expiresOn?.message} required>
              <Controller control={form.control} name="expiresOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={today} placeholder="Pick a date" />} />
            </Field>
            <Field label="Paid by" error={errors.tender?.message} required>
              <Controller control={form.control} name="tender" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={choices(options.tenders)} />} />
            </Field>
            <Field label="Payment reference" error={errors.reference?.message} optional>
              <Input autoComplete="off" maxLength={40} {...form.register("reference")} data-testid="voucher-reference" />
            </Field>
            <Field label="Branch" error={errors.branchId?.message} required>
              <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={choices(options.branches)} />} />
            </Field>
            <Field label="For" error={errors.recipient?.message} hint="Printed on the voucher." optional>
              <Input autoComplete="off" maxLength={100} {...form.register("recipient")} data-testid="voucher-recipient" />
            </Field>
          </div>
          <PosCustomerPicker onPick={(c) => setParty(c?.id)} />
        </form>
      </DialogContent>
    </Dialog>
  );
}
