"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useMemo, useRef, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { toast } from "sonner";
import { isApiError, type SupplierPaymentOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Dialog, DialogClose, DialogContent, DatePicker, Field, Input, Select, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { supplierPaymentFormFor, type SupplierPaymentForm, type SupplierPaymentValues } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useSupplier, useSuppliers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { OPEN_BILLS_SIZE, useOpenBills, usePaymentOptions, useRecordPayment } from "../queries";
import { allocateOldestFirst, paymentProblem, paymentTotals } from "../utils";

type Supplier = { id: string; name: string; code?: string };

/**
 * Record payment (ACC-02): pick the supplier, branch, date, amount and mode; optionally tick off the open bills this payment
 * settles (what is not allocated stays on account); a review step says what will be recorded and that it can't be edited, only
 * reversed. Money is text and decimal.js only. One Idempotency-Key per submission: a retry of the same form returns the same
 * payment. Needs payment.supplier.manage; the API checks everything again (the bill's open amount, the mode, the cheque).
 * Enter submits, Esc closes.
 */
export function RecordPaymentDialog({ open, onOpenChange, initialSupplierId }: { open: boolean; onOpenChange: (open: boolean) => void; initialSupplierId?: string }) {
  const options = usePaymentOptions(open);
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent title="Record payment" description="Pay a supplier, and tick off the bills this payment settles." className="sm:max-w-[760px]" hideClose={false}>
        {options.isError ? (
          <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
            {problemMessage(options.error, "Couldn't load the payment options.")}
          </Callout>
        ) : !options.data ? (
          <Skeleton className="h-64" aria-busy="true" />
        ) : (
          <PaymentForm options={options.data} initialSupplierId={initialSupplierId} onClose={() => onOpenChange(false)} />
        )}
      </DialogContent>
    </Dialog>
  );
}

const CODE_FIELDS = {
  PAYMENT_MODE_UNKNOWN: "modeCode",
  PAYMENT_DATE_INVALID: "paymentDate",
  PAYMENT_CHEQUE_INVALID: "chequeNo",
  PAYMENT_OVER_ALLOCATED: "amount",
  PAYMENT_BRANCH_NOT_FOUND: "branchId",
} as const;

function PaymentForm({ options, initialSupplierId, onClose }: { options: SupplierPaymentOptions; initialSupplierId?: string; onClose: () => void }) {
  const permissions = usePermissions();
  const canSeeBills = permissions.has("party.outstanding.view");
  const modes = options.modes ?? [];
  const branches = options.branches ?? [];
  const limits = options.limits;
  const chequeConfigured = Boolean(options.chequeModesConfigured);
  const schema = useMemo(
    () =>
      supplierPaymentFormFor({
        today: options.today,
        maxFutureDays: limits?.maxFutureDays,
        maxPdcDays: limits?.maxPdcDays,
        maxAllocations: limits?.maxAllocations,
        referenceMax: limits?.referenceMax,
        chequeNoMax: limits?.chequeNoMax,
        chequeBankMax: limits?.chequeBankMax,
        chequeModesConfigured: chequeConfigured,
        chequeModeCodes: modes.filter((m) => m.cheque).map((m) => m.code ?? ""),
      }),
    [options, limits, chequeConfigured, modes],
  );
  const form = useForm<SupplierPaymentForm, unknown, SupplierPaymentValues>({
    resolver: zodResolver(schema),
    defaultValues: { supplierId: "", branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", paymentDate: options.today ?? "", amount: "", modeCode: modes.length === 1 ? (modes[0]?.code ?? "") : "", reference: "", chequeNo: "", chequeDate: "", chequeBank: "", allocations: [] },
  });
  const { errors } = form.formState;
  const { fields, replace } = useFieldArray({ control: form.control, name: "allocations" });
  const record = useRecordPayment();
  const idem = useIdempotencyKey();
  const sentBody = useRef<string | null>(null);

  const [step, setStep] = useState<"form" | "review">("form");
  const [formError, setFormError] = useState<string | null>(null);
  const [byCheque, setByCheque] = useState(false);

  // Supplier: the page's ?supplier= preselects it; otherwise search the active suppliers.
  const [supplier, setSupplier] = useState<Supplier | null>(null);
  const [supplierText, setSupplierText] = useState("");
  const supplierQ = searchTerm(useDebouncedValue(supplierText));
  const supplierHits = useSuppliers({ q: supplierQ, active: true }, 0);
  const preset = useSupplier(initialSupplierId ?? "");
  const presetApplied = useRef(false);
  useEffect(() => {
    if (presetApplied.current || !initialSupplierId || !preset.data) return;
    presetApplied.current = true;
    setSupplier({ id: preset.data.id ?? initialSupplierId, name: preset.data.name ?? "Supplier", code: preset.data.code });
    form.setValue("supplierId", preset.data.id ?? initialSupplierId);
  }, [initialSupplierId, preset.data, form]);

  const supplierId = form.watch("supplierId");
  const branchId = form.watch("branchId");
  const modeCode = form.watch("modeCode");
  const amount = form.watch("amount");
  const watched = form.watch("allocations");
  const selectedMode = modes.find((m) => m.code === modeCode);
  const showCheque = chequeConfigured ? Boolean(selectedMode?.cheque) : byCheque;

  // The open bills of this supplier in this branch (the allocation table). Loaded again only when the supplier or branch changes.
  const bills = useOpenBills(supplierId, branchId, canSeeBills);
  const loadedFor = useRef("");
  useEffect(() => {
    const key = `${supplierId}|${branchId}`;
    if (!bills.data || loadedFor.current === key) return;
    loadedFor.current = key;
    replace((bills.data.bills ?? []).map((b) => ({ invoiceId: b.docId ?? "", docNo: b.docNo ?? "", open: b.openAmount ?? "0", amount: "" })));
  }, [bills.data, supplierId, branchId, replace]);
  useEffect(() => {
    if (!supplierId || !branchId) {
      loadedFor.current = "";
      replace([]);
    }
  }, [supplierId, branchId, replace]);

  const rows = bills.data?.bills ?? [];
  const totals = paymentTotals(amount, watched ?? []);
  const oldestFirst = () => {
    const spread = allocateOldestFirst((watched ?? []).map((a) => ({ invoiceId: a.invoiceId, open: a.open })), amount);
    (watched ?? []).forEach((a, i) => form.setValue(`allocations.${i}.amount`, spread[a.invoiceId] ?? "", { shouldValidate: true }));
  };
  const clearAllocations = () => (watched ?? []).forEach((_, i) => form.setValue(`allocations.${i}.amount`, "", { shouldValidate: true }));

  const toReview = form.handleSubmit(() => {
    setFormError(null);
    setStep("review");
  });

  const submit = form.handleSubmit(async (v) => {
    setFormError(null);
    const chequeOn = Boolean(v.chequeNo && v.chequeDate && v.chequeBank);
    const body = {
      supplierId: v.supplierId,
      branchId: v.branchId,
      paymentDate: v.paymentDate,
      amount: v.amount,
      modeCode: v.modeCode,
      ...(v.reference ? { reference: v.reference } : {}),
      ...(chequeOn ? { chequeNo: v.chequeNo, chequeDate: v.chequeDate, chequeBank: v.chequeBank } : {}),
      allocations: v.allocations.filter((a) => a.amount !== "").map((a) => ({ invoiceId: a.invoiceId, amount: a.amount })),
    };
    // The same submission keeps its key; changed content (after a failed try) is a new payment with a new key.
    const json = JSON.stringify(body);
    if (sentBody.current !== null && sentBody.current !== json) idem.reset();
    sentBody.current = json;
    try {
      const done = await record.mutateAsync({ body, idempotencyKey: idem.get() });
      idem.reset();
      toast.success(`Payment ${done.docNo ?? ""} recorded.`);
      onClose();
    } catch (e) {
      if (isApiError(e) && e.status < 500 && e.code !== "NETWORK_ERROR") idem.reset();
      setStep("form");
      if (isApiError(e) && e.fieldErrors.length > 0) {
        const message = applyApiError(e, form.setError, CODE_FIELDS);
        if (message) setFormError(message);
        return;
      }
      const field = isApiError(e) ? CODE_FIELDS[e.code as keyof typeof CODE_FIELDS] : undefined;
      if (field && isApiError(e)) {
        form.setError(field, { type: "server", message: paymentProblem(e.code, e.detail) ?? problemMessage(e) });
        return;
      }
      setFormError(isApiError(e) ? (paymentProblem(e.code, e.detail) ?? problemMessage(e, "Couldn't record the payment.")) : problemMessage(e, "Couldn't record the payment."));
      if (isApiError(e) && (e.code === "PAYMENT_ALLOCATION_EXCEEDS_OPEN" || e.code === "PAYMENT_INVOICE_INVALID")) {
        loadedFor.current = "";
        void bills.refetch();
      }
    }
  });

  const modeLabel = selectedMode?.name ?? "";
  const branchLabel = branches.find((b) => b.id === branchId)?.name ?? "";
  const allocatedRows = (watched ?? []).filter((a) => a.amount !== "");

  if (step === "review") {
    const v = form.getValues();
    return (
      <form onSubmit={submit} noValidate className="flex flex-col gap-4" data-testid="payment-review">
        <Callout tone="warning" title="Check before you record">
          You are paying <strong>{supplier?.name}</strong> <strong>{formatMoney(v.amount)}</strong>. Once recorded, a payment can&rsquo;t be edited. If it is wrong, reverse it and record it again.
        </Callout>
        <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-[13px]">
          <Fact label="Supplier" value={supplier?.name} />
          <Fact label="Branch" value={branchLabel} />
          <Fact label="Date" value={formatDate(v.paymentDate)} />
          <Fact label="Mode" value={modeLabel} />
          {v.reference && <Fact label="Reference" value={v.reference} />}
          {v.chequeNo && <Fact label="Cheque" value={`${v.chequeNo} · ${v.chequeBank} · ${formatDate(v.chequeDate)}`} />}
          <Fact label="Settles" value={allocatedRows.length === 0 ? "No bill (kept on account)" : `${allocatedRows.length} ${allocatedRows.length === 1 ? "bill" : "bills"}: ${formatMoney(totals.allocated)}`} />
          <Fact label="On account" value={formatMoney(totals.onAccount)} />
        </dl>
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button type="button" variant="outline" onClick={() => setStep("form")} disabled={record.isPending}>
            Back
          </Button>
          <Button type="submit" loading={record.isPending} data-testid="payment-confirm" autoFocus>
            Record payment
          </Button>
        </div>
      </form>
    );
  }

  return (
    <form onSubmit={toReview} noValidate className="flex flex-col gap-4" data-testid="payment-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex flex-col gap-1.5" data-testid="payment-supplier">
        {supplier ? (
          <Field label="Supplier" required error={errors.supplierId?.message}>
            <div className="flex items-center justify-between gap-3 rounded-tile px-3 py-2 shadow-[inset_0_0_0_1px_var(--line)]">
              <span className="min-w-0">
                <span className="block truncate text-[13.5px] font-medium text-ink" data-testid="payment-supplier-name">{supplier.name}</span>
                {supplier.code && <span className="block font-mono text-[12px] text-ink-3">{supplier.code}</span>}
              </span>
              <Button type="button" variant="outline" size="sm" onClick={() => { setSupplier(null); form.setValue("supplierId", ""); setSupplierText(""); }} data-testid="payment-supplier-change">
                Change
              </Button>
            </div>
          </Field>
        ) : (
          <SearchPicker
            label="Supplier"
            required
            placeholder="Search a supplier"
            testId="payment-supplier-picker"
            text={supplierText}
            onTextChange={setSupplierText}
            hits={supplierHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: [s.gstin, s.phone].filter(Boolean).join(" · ") || undefined }))}
            searching={supplierHits.isFetching}
            active={Boolean(supplierQ)}
            error={supplierHits.isError ? problemMessage(supplierHits.error, "Couldn't search the suppliers.") : null}
            emptyText="No active supplier matches."
            onPick={(id) => {
              const s = supplierHits.data?.items?.find((x) => x.id === id);
              if (!s?.id) return;
              setSupplier({ id: s.id, name: s.name ?? "Supplier", code: s.code });
              form.setValue("supplierId", s.id, { shouldValidate: true });
            }}
            fieldError={errors.supplierId?.message}
          />
        )}
      </div>

      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Branch" required error={errors.branchId?.message}>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" />} />
        </Field>
        <Field label="Payment date" required error={errors.paymentDate?.message}>
          <Controller control={form.control} name="paymentDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} max={options.today} />} />
        </Field>
        <Field label="Amount" required error={errors.amount?.message}>
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" data-testid="payment-amount" {...form.register("amount")} />
        </Field>
        <Field label="Paid by" required error={errors.modeCode?.message}>
          <Controller control={form.control} name="modeCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={modes.map((m) => ({ value: m.code ?? "", label: m.name ?? "" }))} placeholder={modes.length === 0 ? "No payment modes yet" : "Choose a mode"} />} />
        </Field>
      </div>
      {modes.length === 0 && <Callout tone="warning">No payment modes are set up. Ask the owner to add them in Document masters, Payment modes.</Callout>}

      <Field label="Reference" optional error={errors.reference?.message} hint="A bank reference, UTR or note.">
        <Input autoComplete="off" data-testid="payment-reference" {...form.register("reference")} />
      </Field>

      {!chequeConfigured && (
        <label className="flex items-center gap-2 text-[13px] text-ink">
          <Checkbox
            checked={byCheque}
            onChange={(e) => {
              setByCheque(e.target.checked);
              if (!e.target.checked) ["chequeNo", "chequeDate", "chequeBank"].forEach((n) => form.setValue(n as "chequeNo", ""));
            }}
            data-testid="payment-by-cheque"
          />
          Paid by cheque
        </label>
      )}
      {showCheque && (
        <div className="grid gap-3 sm:grid-cols-3" data-testid="payment-cheque">
          <Field label="Cheque number" required error={errors.chequeNo?.message}>
            <Input autoComplete="off" {...form.register("chequeNo")} />
          </Field>
          <Field label="Cheque date" required error={errors.chequeDate?.message} hint="A later date makes it a post-dated cheque.">
            <Controller control={form.control} name="chequeDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} />} />
          </Field>
          <Field label="Bank" required error={errors.chequeBank?.message}>
            <Input autoComplete="off" {...form.register("chequeBank")} />
          </Field>
        </div>
      )}

      <section className="flex flex-col gap-2" aria-label="Bills this payment settles" data-testid="payment-bills">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-[13px] font-medium text-ink">Bills this payment settles</h3>
          <div className="flex gap-2">
            <Button type="button" variant="outline" size="sm" onClick={oldestFirst} disabled={rows.length === 0} data-testid="payment-oldest-first">
              Allocate oldest first
            </Button>
            <Button type="button" variant="outline" size="sm" onClick={clearAllocations} disabled={rows.length === 0}>
              Clear
            </Button>
          </div>
        </div>
        {!canSeeBills ? (
          <p className="text-[12.5px] text-ink-3">You can&rsquo;t see the supplier&rsquo;s open bills, so this payment will be kept on account.</p>
        ) : !supplierId || !branchId ? (
          <p className="text-[12.5px] text-ink-3">Choose the supplier and branch to see their open bills.</p>
        ) : bills.isError ? (
          <Callout tone="critical" action={<Button type="button" variant="outline" size="sm" onClick={() => void bills.refetch()}>Try again</Button>}>
            {problemMessage(bills.error, "Couldn't load the open bills.")}
          </Callout>
        ) : bills.isPending ? (
          <Skeleton className="h-20" />
        ) : rows.length === 0 ? (
          <p className="text-[12.5px] text-ink-3" data-testid="payment-no-bills">This supplier has no open bills in this branch. The payment will be kept on account.</p>
        ) : (
          <div className="max-h-64 overflow-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
            <table className="w-full min-w-[520px] text-[13px]">
              <thead className="sticky top-0 bg-raised text-left text-[12px] text-ink-3">
                <tr>
                  <th className="px-3 py-2 font-medium">Bill no.</th>
                  <th className="px-3 py-2 font-medium">Due</th>
                  <th className="px-3 py-2 text-right font-medium">Open</th>
                  <th className="w-40 px-3 py-2 text-right font-medium">Pay now</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {fields.map((f, i) => {
                  const bill = rows.find((r) => r.docId === f.invoiceId);
                  return (
                    <tr key={f.id} data-testid="payment-bill">
                      <td className="px-3 py-1.5 font-mono">{f.docNo}</td>
                      <td className="px-3 py-1.5 tabular-nums text-ink-2">{formatDate(bill?.dueDate)}</td>
                      <td className="px-3 py-1.5 text-right tabular-nums">{formatMoney(f.open)}</td>
                      <td className="px-3 py-1.5">
                        <Input inputMode="decimal" autoComplete="off" aria-label={`Amount to pay on bill ${f.docNo}`} aria-invalid={Boolean(errors.allocations?.[i]?.amount)} className="text-right tabular-nums" {...form.register(`allocations.${i}.amount`)} />
                        {errors.allocations?.[i]?.amount && <p role="alert" className="mt-1 text-right text-[12px] text-critical">{errors.allocations[i]?.amount?.message}</p>}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
        {(bills.data?.totalItems ?? 0) > OPEN_BILLS_SIZE && <p className="text-[12px] text-ink-3">Showing the {OPEN_BILLS_SIZE} oldest open bills.</p>}
        {errors.allocations?.message && <p role="alert" className="text-[12px] text-critical">{errors.allocations.message}</p>}
      </section>

      <dl className="grid grid-cols-3 gap-3 rounded-tile bg-hover px-3 py-2.5 text-[13px]" data-testid="payment-totals">
        <Total label="Payment" value={formatMoney(safeAmount(amount))} />
        <Total label="Allocated to bills" value={formatMoney(totals.allocated)} />
        <Total label="On account" value={formatMoney(totals.onAccount)} warn={totals.over} />
      </dl>

      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <DialogClose asChild>
          <Button type="button" variant="outline">Cancel</Button>
        </DialogClose>
        <Button type="submit" data-testid="payment-review-button" disabled={modes.length === 0}>
          Review payment
        </Button>
      </div>
    </form>
  );
}

/** Shows what is typed as money only while it is money text; anything else shows as zero until it is fixed. */
function safeAmount(text: string): string {
  return /^[0-9]{1,14}(\.[0-9]{1,4})?$/.test(text.trim()) ? text.trim() : "0";
}

function Total({ label, value, warn }: { label: string; value: string; warn?: boolean }) {
  return (
    <div>
      <dt className="text-ink-3">{label}</dt>
      <dd className={warn ? "font-medium tabular-nums text-critical" : "font-medium tabular-nums text-ink"}>{value}</dd>
    </div>
  );
}

function Fact({ label, value }: { label: string; value?: string }) {
  return (
    <div className="min-w-0">
      <dt className="text-ink-4">{label}</dt>
      <dd className="break-words text-ink">{value || "—"}</dd>
    </div>
  );
}
