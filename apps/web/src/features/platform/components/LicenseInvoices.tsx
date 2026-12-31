"use client";

import { useCallback, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { LicenseInvoice, SoldLicense } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Field, Input, Select, Skeleton, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { licenseInvoiceForm, type LicenseInvoiceValues } from "@marunthagam/validation";
import { useSignupOptions } from "@/features/auth/queries";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCreditNote, useLicenseInvoices, useRaiseInvoice, useRecordPayment } from "../licenseInvoiceQueries";
import { LicenseInvoiceDocument } from "./LicenseInvoiceDocument";
import { PrintOnly } from "./PrintOnly";

function RaiseForm({ licence, onDone }: { licence: SoldLicense; onDone: () => void }) {
  const raise = useRaiseInvoice(licence.id ?? "");
  // The public state list (the same one sign-up offers); no staff-only copy is needed.
  const states = (useSignupOptions().data?.states ?? []).map((x) => ({ value: x.code ?? "", label: x.name ?? "" }));
  // One key per opened form, so a second press never raises a second invoice.
  const [requestKey] = useState(() => crypto.randomUUID());
  const form = useForm<LicenseInvoiceValues>({ resolver: zodResolver(licenseInvoiceForm), defaultValues: { amount: "", buyerAddress: "", buyerGstin: licence.buyerGstin ?? "", buyerStateCode: "", sendEmail: true } });
  const errors = form.formState.errors;
  const [error, setError] = useState<string | null>(null);
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await raise.mutateAsync({ v, key: requestKey });
      onDone();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-3" data-testid="license-invoice-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Amount before GST" error={errors.amount?.message}>
        <Input inputMode="decimal" {...form.register("amount")} />
      </Field>
      <Field label="Buyer address" error={errors.buyerAddress?.message}>
        <Textarea rows={2} maxLength={500} {...form.register("buyerAddress")} />
      </Field>
      <Field label="Buyer GSTIN (optional)" error={errors.buyerGstin?.message}>
        <Input maxLength={15} {...form.register("buyerGstin")} />
      </Field>
      <Field label="Buyer state" hint="Not needed with a GSTIN." error={errors.buyerStateCode?.message}>
        <Controller control={form.control} name="buyerStateCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={states} />} />
      </Field>
      <label className="flex items-center gap-2 text-[13px] text-ink">
        <Checkbox {...form.register("sendEmail")} />
        Email it to the buyer
      </label>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={raise.isPending}>
          Raise invoice
        </Button>
      </div>
    </form>
  );
}

function CreditForm({ licenceId, invoice, onDone }: { licenceId: string; invoice: LicenseInvoice; onDone: () => void }) {
  const credit = useCreditNote(licenceId);
  const [requestKey] = useState(() => crypto.randomUUID());
  const [reason, setReason] = useState("");
  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (reason.trim().length >= 3) void credit.mutateAsync({ invoiceId: invoice.id ?? "", reason, key: requestKey }).then(onDone, () => undefined);
  };
  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-2" data-testid="credit-note-form">
      <p className="text-[13px] text-ink">{`A credit note reverses all of ${invoice.number} and can't be undone.`}</p>
      {credit.isError && <Callout tone="critical">{problemMessage(credit.error, "Couldn't raise the credit note.")}</Callout>}
      <Field label="Reason" hint="3 to 300 characters.">
        <Textarea rows={2} maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} />
      </Field>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" variant="destructive" loading={credit.isPending} disabled={reason.trim().length < 3}>
          Raise credit note
        </Button>
      </div>
    </form>
  );
}

function PaymentForm({ invoice, onDone }: { invoice: LicenseInvoice; onDone: () => void }) {
  const record = useRecordPayment();
  const [requestKey] = useState(() => crypto.randomUUID());
  const [v, setV] = useState({ paidOn: "", amount: "", reference: "" });
  const ready = v.paidOn !== "" && /^[0-9]{1,13}(\.[0-9]{1,2})?$/.test(v.amount) && v.reference.trim() !== "";
  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (ready) void record.mutateAsync({ invoiceId: invoice.id ?? "", ...v, key: requestKey }).then(onDone, () => undefined);
  };
  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-2" data-testid="payment-form">
      <p className="text-[13px] text-ink">{`Payment received for ${invoice.number}`}</p>
      {record.isError && <Callout tone="critical">{problemMessage(record.error, "Couldn't record the payment.")}</Callout>}
      <Field label="Received on">
        <DatePicker value={v.paidOn} onChange={(paidOn) => setV({ ...v, paidOn })} />
      </Field>
      <Field label="Amount received">
        <Input inputMode="decimal" value={v.amount} onChange={(e) => setV({ ...v, amount: e.target.value })} />
      </Field>
      <Field label="Reference" hint="Bank or UPI reference.">
        <Input maxLength={100} value={v.reference} onChange={(e) => setV({ ...v, reference: e.target.value })} />
      </Field>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={record.isPending} disabled={!ready}>
          Record payment
        </Button>
      </div>
    </form>
  );
}

/** LIC-11: the invoices of one license. */
export function LicenseInvoices({ licence, canManage }: { licence: SoldLicense; canManage: boolean }) {
  const invoices = useLicenseInvoices(licence.id ?? "");
  const [raising, setRaising] = useState(false);
  const [crediting, setCrediting] = useState<LicenseInvoice | null>(null);
  const [printing, setPrinting] = useState<LicenseInvoice | null>(null);
  const [paying, setPaying] = useState<LicenseInvoice | null>(null);
  const printed = useCallback(() => setPrinting(null), []);
  const list = invoices.data?.items ?? [];
  const credited = new Set(list.map((i) => i.originalId).filter(Boolean));

  return (
    <section className="flex flex-col gap-2" data-testid="license-invoices">
      <h3 className="text-[13.5px] font-medium text-ink">Invoices</h3>
      {invoices.isError && <Callout tone="critical">{problemMessage(invoices.error, "Couldn't load the invoices.")}</Callout>}
      {invoices.isPending && <Skeleton className="h-10" />}
      {invoices.data && !invoices.data.ready && <Callout tone="warning">Enter Marunthagam&rsquo;s billing details before raising an invoice.</Callout>}
      {invoices.data && list.length === 0 && <p className="text-[12.5px] text-ink-3">No invoice yet.</p>}
      <ul className="flex flex-col divide-y divide-line text-[12.5px]">
        {list.map((i) => (
          <li key={i.id} className="flex flex-wrap items-center gap-2 py-2">
            <span className="min-w-0 flex-1 basis-40 text-ink">{`${i.number} · ${formatDate(i.issuedOn ?? "")} · ${formatMoney(i.total)}${i.kind === "CREDIT_NOTE" ? " · credit note" : ""}`}</span>
            <Button type="button" variant="outline" size="sm" onClick={() => setPrinting(i)} aria-label={`Print ${i.number}`}>
              Print / PDF
            </Button>
            {canManage && i.kind === "INVOICE" && !credited.has(i.id) && (
              <Button type="button" variant="ghost" size="sm" onClick={() => setCrediting(i)} aria-label={`Credit note for ${i.number}`}>
                Credit note
              </Button>
            )}
            {canManage && i.kind === "INVOICE" && !credited.has(i.id) && (
              <Button type="button" variant="ghost" size="sm" onClick={() => setPaying(i)} aria-label={`Record payment for ${i.number}`}>
                Payment
              </Button>
            )}
          </li>
        ))}
      </ul>
      {canManage && invoices.data?.ready && licence.status !== "REVOKED" && !raising && (
        <div>
          <Button type="button" variant="outline" size="sm" onClick={() => setRaising(true)}>
            Raise invoice
          </Button>
        </div>
      )}
      {raising && <RaiseForm licence={licence} onDone={() => setRaising(false)} />}
      {crediting && <CreditForm licenceId={licence.id ?? ""} invoice={crediting} onDone={() => setCrediting(null)} />}
      {paying && <PaymentForm invoice={paying} onDone={() => setPaying(null)} />}
      {printing && (
        <PrintOnly onDone={printed}>
          <LicenseInvoiceDocument invoice={printing} />
        </PrintOnly>
      )}
    </section>
  );
}
