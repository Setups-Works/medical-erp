"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState, type ReactNode } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type GiftVoucher, type GiftVoucherOptions } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, Select, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { giftVoucherExtendForm, giftVoucherRefundForm, type GiftVoucherExtendValues, type GiftVoucherRefundValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCloseVoucher, useExtendVoucher, useRefundVoucher } from "../queries";
import { BUSINESS_ZONE } from "../utils";

export type VoucherChange = "refund" | "extend" | "close";
type Props = { voucher: GiftVoucher; tenders: NonNullable<GiftVoucherOptions["tenders"]>; onDone: () => void };

const CONFLICT = "This voucher changed just now, for example a bill used it. Close it and open it again.";
const isConflict = (e: unknown) => isApiError(e) && e.code === "COMMON_VERSION_CONFLICT";

/** The one change being made to an open voucher. */
export function VoucherChangeForm({ change, ...props }: Props & { change: VoucherChange }) {
  return change === "refund" ? <Refund {...props} /> : change === "extend" ? <Extend {...props} /> : <Close {...props} />;
}

function Refund({ voucher, tenders, onDone }: Props) {
  const refund = useRefundVoucher();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<GiftVoucherRefundValues>({ resolver: zodResolver(giftVoucherRefundForm), defaultValues: { tender: tenders[0]?.code ?? "", reference: "", reason: "" } });
  const { errors, isSubmitting } = form.formState;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await refund.mutateAsync({ id: voucher.id ?? "", version: voucher.version ?? 0, tender: v.tender, reference: v.reference || undefined, reason: v.reason });
      onDone();
    } catch (e) {
      setError(isConflict(e) ? CONFLICT : applyApiError(e, form.setError, { SALES_VOUCHER_TENDER_INVALID: "tender" }));
    }
  });
  return (
    <Panel title={`Give ${formatMoney(voucher.balance)} back`} error={error} busy={isSubmitting} action="Give money back" onCancel={onDone} onSubmit={submit}>
      <Field label="Paid back by" error={errors.tender?.message} required>
        <Controller control={form.control} name="tender" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={tenders.map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))} />} />
      </Field>
      <Field label="Payment reference" error={errors.reference?.message} optional>
        <Input autoComplete="off" maxLength={40} {...form.register("reference")} />
      </Field>
      <Field label="Reason" error={errors.reason?.message} required>
        <Input autoComplete="off" maxLength={200} {...form.register("reason")} data-testid="voucher-reason" />
      </Field>
    </Panel>
  );
}

function Extend({ voucher, onDone }: Props) {
  const extend = useExtendVoucher();
  const [error, setError] = useState<string | null>(null);
  const today = isoDateInZone(BUSINESS_ZONE);
  const present = voucher.expiresOn ?? "";
  const form = useForm<GiftVoucherExtendValues>({ resolver: zodResolver(giftVoucherExtendForm(present, today)), defaultValues: { expiresOn: "", reason: "" } });
  const { errors, isSubmitting } = form.formState;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await extend.mutateAsync({ id: voucher.id ?? "", version: voucher.version ?? 0, ...v });
      onDone();
    } catch (e) {
      setError(isConflict(e) ? CONFLICT : applyApiError(e, form.setError, { SALES_VOUCHER_EXPIRY_INVALID: "expiresOn" }));
    }
  });
  return (
    <Panel title="Give it a later last day" error={error} busy={isSubmitting} action="Save last day" onCancel={onDone} onSubmit={submit}>
      <Field label="New last day" error={errors.expiresOn?.message} required>
        <Controller control={form.control} name="expiresOn" render={({ field }) => <DatePicker value={field.value || undefined} onChange={field.onChange} min={present > today ? present : today} placeholder="Pick a date" />} />
      </Field>
      <Field label="Reason" error={errors.reason?.message} required>
        <Input autoComplete="off" maxLength={200} {...form.register("reason")} data-testid="voucher-reason" />
      </Field>
    </Panel>
  );
}

function Close({ voucher, onDone }: Props) {
  const close = useCloseVoucher();
  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await close.mutateAsync({ id: voucher.id ?? "", version: voucher.version ?? 0 });
      onDone();
    } catch {
      // shown from close.error
    }
  };
  return (
    <Panel
      title="Close this voucher"
      error={close.isError ? (isConflict(close.error) ? CONFLICT : problemMessage(close.error, "Couldn't close the voucher. Try again.")) : null}
      busy={close.isPending}
      action="Close voucher"
      onCancel={onDone}
      onSubmit={submit}
    >
      <p className="text-[13px] text-ink-2">{formatMoney(voucher.balance)} becomes income in the books and the customer can&rsquo;t use the voucher again. If the customer may still come, give it a later last day instead.</p>
    </Panel>
  );
}

type PanelProps = { title: string; error: string | null; busy: boolean; action: string; onCancel: () => void; onSubmit: (e: React.FormEvent) => void; children: ReactNode };

function Panel({ title, error, busy, action, onCancel, onSubmit, children }: PanelProps) {
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="voucher-change">
      <h3 className="text-[13.5px] font-semibold text-ink">{title}</h3>
      {error && <Callout tone="critical">{error}</Callout>}
      {children}
      <div className="flex justify-end gap-2">
        <Button type="button" variant="outline" size="sm" onClick={onCancel} disabled={busy}>Cancel</Button>
        <Button type="submit" size="sm" loading={busy} data-testid="voucher-change-save">{action}</Button>
      </div>
    </form>
  );
}
