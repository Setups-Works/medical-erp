"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useMemo, useRef, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { toast } from "sonner";
import { isApiError, type CustomerReceiptOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Dialog, DialogClose, DialogContent, DatePicker, Field, Input, Select, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { customerReceiptFormFor, type CustomerReceiptForm, type CustomerReceiptValues } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomer, useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { OPEN_INVOICES_SIZE, useOpenInvoices, useReceiptOptions, useRecordReceipt } from "../receiptQueries";
import { allocateOldestFirst, receiptProblem, receiptTotals } from "../receiptUtils";

type Customer = { id: string; name: string; code?: string };

/**
 * Record receipt (ACC-02): pick the customer, branch, date, amount and mode; optionally tick off the open invoices this receipt
 * settles (what is not allocated stays on account); a review step says what will be recorded and that it can't be edited, only
 * reversed. Money is text and decimal.js only. One Idempotency-Key per submission: a retry of the same form returns the same
 * receipt. Needs payment.customer.manage; the API checks everything again (the bill's open amount, the mode, the cheque).
 * Enter submits, Esc closes.
 */
export function RecordReceiptDialog({ open, onOpenChange, initialCustomerId }: { open: boolean; onOpenChange: (open: boolean) => void; initialCustomerId?: string }) {
  const options = useReceiptOptions(open);
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent title="Record receipt" description="Money a customer paid you, and the invoices it settles." className="sm:max-w-[760px]" hideClose={false}>
        {options.isError ? (
          <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
            {problemMessage(options.error, "Couldn't load the receipt options.")}
          </Callout>
        ) : !options.data ? (
          <Skeleton className="h-64" aria-busy="true" />
        ) : (
          <ReceiptForm options={options.data} initialCustomerId={initialCustomerId} onClose={() => onOpenChange(false)} />
        )}
      </DialogContent>
    </Dialog>
  );
}

const CODE_FIELDS = {
  RECEIPT_MODE_UNKNOWN: "modeCode",
  RECEIPT_DATE_INVALID: "receiptDate",
  RECEIPT_CHEQUE_INVALID: "chequeNo",
  RECEIPT_OVER_ALLOCATED: "amount",
  RECEIPT_BRANCH_NOT_FOUND: "branchId",
} as const;

function ReceiptForm({ options, initialCustomerId, onClose }: { options: CustomerReceiptOptions; initialCustomerId?: string; onClose: () => void }) {
  const permissions = usePermissions();
  const canSeeInvoices = permissions.has("party.outstanding.view");
  const modes = options.modes ?? [];
  const branches = options.branches ?? [];
  const limits = options.limits;
  const chequeConfigured = Boolean(options.chequeModesConfigured);
  const schema = useMemo(
    () =>
      customerReceiptFormFor({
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
  const form = useForm<CustomerReceiptForm, unknown, CustomerReceiptValues>({
    resolver: zodResolver(schema),
    defaultValues: { customerId: "", branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", receiptDate: options.today ?? "", amount: "", modeCode: modes.length === 1 ? (modes[0]?.code ?? "") : "", reference: "", chequeNo: "", chequeDate: "", chequeBank: "", allocations: [] },
  });
  const { errors } = form.formState;
  const { fields, replace } = useFieldArray({ control: form.control, name: "allocations" });
  const record = useRecordReceipt();
  const idem = useIdempotencyKey();
  const sentBody = useRef<string | null>(null);

  const [step, setStep] = useState<"form" | "review">("form");
  const [formError, setFormError] = useState<string | null>(null);
  const [byCheque, setByCheque] = useState(false);

  // Customer: the page's ?customer= preselects it; otherwise search the active customers.
  const [customer, setCustomer] = useState<Customer | null>(null);
  const [customerText, setCustomerText] = useState("");
  const customerQ = searchTerm(useDebouncedValue(customerText));
  const customerHits = useCustomers({ q: customerQ, active: true }, 0);
  const preset = useCustomer(initialCustomerId ?? "");
  const presetApplied = useRef(false);
  useEffect(() => {
    if (presetApplied.current || !initialCustomerId || !preset.data) return;
    presetApplied.current = true;
    setCustomer({ id: preset.data.id ?? initialCustomerId, name: preset.data.name ?? "Customer", code: preset.data.code });
    form.setValue("customerId", preset.data.id ?? initialCustomerId);
  }, [initialCustomerId, preset.data, form]);

  const customerId = form.watch("customerId");
  const branchId = form.watch("branchId");
  const modeCode = form.watch("modeCode");
  const amount = form.watch("amount");
  const watched = form.watch("allocations");
  const selectedMode = modes.find((m) => m.code === modeCode);
  const showCheque = chequeConfigured ? Boolean(selectedMode?.cheque) : byCheque;

  // The open invoices of this customer in this branch (the allocation table). Loaded again only when the customer or branch changes.
  const invoices = useOpenInvoices(customerId, branchId, canSeeInvoices);
  const loadedFor = useRef("");
  useEffect(() => {
    const key = `${customerId}|${branchId}`;
    if (!invoices.data || loadedFor.current === key) return;
    loadedFor.current = key;
    replace((invoices.data.invoices ?? []).map((b) => ({ invoiceId: b.docId ?? "", docNo: b.docNo ?? "", open: b.openAmount ?? "0", amount: "" })));
  }, [invoices.data, customerId, branchId, replace]);
  useEffect(() => {
    if (!customerId || !branchId) {
      loadedFor.current = "";
      replace([]);
    }
  }, [customerId, branchId, replace]);

  const rows = invoices.data?.invoices ?? [];
  const totals = receiptTotals(amount, watched ?? []);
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
      customerId: v.customerId,
      branchId: v.branchId,
      receiptDate: v.receiptDate,
      amount: v.amount,
      modeCode: v.modeCode,
      ...(v.reference ? { reference: v.reference } : {}),
      ...(chequeOn ? { chequeNo: v.chequeNo, chequeDate: v.chequeDate, chequeBank: v.chequeBank } : {}),
      allocations: v.allocations.filter((a) => a.amount !== "").map((a) => ({ invoiceId: a.invoiceId, amount: a.amount })),
    };
    // The same submission keeps its key; changed content (after a failed try) is a new receipt with a new key.
    const json = JSON.stringify(body);
    if (sentBody.current !== null && sentBody.current !== json) idem.reset();
    sentBody.current = json;
    try {
      const done = await record.mutateAsync({ body, idempotencyKey: idem.get() });
      idem.reset();
      toast.success(`Receipt ${done.docNo ?? ""} recorded.`);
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
        form.setError(field, { type: "server", message: receiptProblem(e.code, e.detail) ?? problemMessage(e) });
        return;
      }
      setFormError(isApiError(e) ? (receiptProblem(e.code, e.detail) ?? problemMessage(e, "Couldn't record the receipt.")) : problemMessage(e, "Couldn't record the receipt."));
      if (isApiError(e) && (e.code === "RECEIPT_ALLOCATION_EXCEEDS_OPEN" || e.code === "RECEIPT_INVOICE_INVALID")) {
        loadedFor.current = "";
        void invoices.refetch();
      }
    }
  });

  const modeLabel = selectedMode?.name ?? "";
  const branchLabel = branches.find((b) => b.id === branchId)?.name ?? "";
  const allocatedRows = (watched ?? []).filter((a) => a.amount !== "");

  if (step === "review") {
    const v = form.getValues();
    return (
      <form onSubmit={submit} noValidate className="flex flex-col gap-4" data-testid="receipt-review">
        <Callout tone="warning" title="Check before you record">
          You are recording money from <strong>{customer?.name}</strong> <strong>{formatMoney(v.amount)}</strong>. Once recorded, a receipt can&rsquo;t be edited. If it is wrong, reverse it and record it again.
        </Callout>
        <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-[13px]">
          <Fact label="Customer" value={customer?.name} />
          <Fact label="Branch" value={branchLabel} />
          <Fact label="Date" value={formatDate(v.receiptDate)} />
          <Fact label="Mode" value={modeLabel} />
          {v.reference && <Fact label="Reference" value={v.reference} />}
          {v.chequeNo && <Fact label="Cheque" value={`${v.chequeNo} · ${v.chequeBank} · ${formatDate(v.chequeDate)}`} />}
          <Fact label="Settles" value={allocatedRows.length === 0 ? "No invoice (kept on account)" : `${allocatedRows.length} ${allocatedRows.length === 1 ? "invoice" : "invoices"}: ${formatMoney(totals.allocated)}`} />
          <Fact label="On account" value={formatMoney(totals.onAccount)} />
        </dl>
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button type="button" variant="outline" onClick={() => setStep("form")} disabled={record.isPending}>
            Back
          </Button>
          <Button type="submit" loading={record.isPending} data-testid="receipt-confirm" autoFocus>
            Record receipt
          </Button>
        </div>
      </form>
    );
  }

  return (
    <form onSubmit={toReview} noValidate className="flex flex-col gap-4" data-testid="receipt-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex flex-col gap-1.5" data-testid="receipt-customer">
        {customer ? (
          <Field label="Customer" required error={errors.customerId?.message}>
            <div className="flex items-center justify-between gap-3 rounded-tile px-3 py-2 shadow-[inset_0_0_0_1px_var(--line)]">
              <span className="min-w-0">
                <span className="block truncate text-[13.5px] font-medium text-ink" data-testid="receipt-customer-name">{customer.name}</span>
                {customer.code && <span className="block font-mono text-[12px] text-ink-3">{customer.code}</span>}
              </span>
              <Button type="button" variant="outline" size="sm" onClick={() => { setCustomer(null); form.setValue("customerId", ""); setCustomerText(""); }} data-testid="receipt-customer-change">
                Change
              </Button>
            </div>
          </Field>
        ) : (
          <SearchPicker
            label="Customer"
            required
            placeholder="Search a customer"
            testId="receipt-customer-picker"
            text={customerText}
            onTextChange={setCustomerText}
            hits={customerHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: [s.gstin, s.phone].filter(Boolean).join(" · ") || undefined }))}
            searching={customerHits.isFetching}
            active={Boolean(customerQ)}
            error={customerHits.isError ? problemMessage(customerHits.error, "Couldn't search the customers.") : null}
            emptyText="No active customer matches."
            onPick={(id) => {
              const s = customerHits.data?.items?.find((x) => x.id === id);
              if (!s?.id) return;
              setCustomer({ id: s.id, name: s.name ?? "Customer", code: s.code });
              form.setValue("customerId", s.id, { shouldValidate: true });
            }}
            fieldError={errors.customerId?.message}
          />
        )}
      </div>

      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Branch" required error={errors.branchId?.message}>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" />} />
        </Field>
        <Field label="Receipt date" required error={errors.receiptDate?.message}>
          <Controller control={form.control} name="receiptDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} max={options.today} />} />
        </Field>
        <Field label="Amount" required error={errors.amount?.message}>
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" data-testid="receipt-amount" {...form.register("amount")} />
        </Field>
        <Field label="Received by" required error={errors.modeCode?.message}>
          <Controller control={form.control} name="modeCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={modes.map((m) => ({ value: m.code ?? "", label: m.name ?? "" }))} placeholder={modes.length === 0 ? "No receipt modes yet" : "Choose a mode"} />} />
        </Field>
      </div>
      {modes.length === 0 && <Callout tone="warning">No receipt modes are set up. Ask the owner to add them in Document masters, Payment modes.</Callout>}

      <Field label="Reference" optional error={errors.reference?.message} hint="A bank reference, UTR or note.">
        <Input autoComplete="off" data-testid="receipt-reference" {...form.register("reference")} />
      </Field>

      {!chequeConfigured && (
        <label className="flex items-center gap-2 text-[13px] text-ink">
          <Checkbox
            checked={byCheque}
            onChange={(e) => {
              setByCheque(e.target.checked);
              if (!e.target.checked) ["chequeNo", "chequeDate", "chequeBank"].forEach((n) => form.setValue(n as "chequeNo", ""));
            }}
            data-testid="receipt-by-cheque"
          />
          Received by cheque
        </label>
      )}
      {showCheque && (
        <div className="grid gap-3 sm:grid-cols-3" data-testid="receipt-cheque">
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

      <section className="flex flex-col gap-2" aria-label="Invoices this receipt settles" data-testid="receipt-invoices">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-[13px] font-medium text-ink">Invoices this receipt settles</h3>
          <div className="flex gap-2">
            <Button type="button" variant="outline" size="sm" onClick={oldestFirst} disabled={rows.length === 0} data-testid="receipt-oldest-first">
              Allocate oldest first
            </Button>
            <Button type="button" variant="outline" size="sm" onClick={clearAllocations} disabled={rows.length === 0}>
              Clear
            </Button>
          </div>
        </div>
        {!canSeeInvoices ? (
          <p className="text-[12.5px] text-ink-3">You can&rsquo;t see the customer&rsquo;s open invoices, so this receipt will be kept on account.</p>
        ) : !customerId || !branchId ? (
          <p className="text-[12.5px] text-ink-3">Choose the customer and branch to see their open invoices.</p>
        ) : invoices.isError ? (
          <Callout tone="critical" action={<Button type="button" variant="outline" size="sm" onClick={() => void invoices.refetch()}>Try again</Button>}>
            {problemMessage(invoices.error, "Couldn't load the open invoices.")}
          </Callout>
        ) : invoices.isPending ? (
          <Skeleton className="h-20" />
        ) : rows.length === 0 ? (
          <p className="text-[12.5px] text-ink-3" data-testid="receipt-no-invoices">This customer has no open invoices in this branch. The receipt will be kept on account.</p>
        ) : (
          <div className="max-h-64 overflow-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
            <table className="w-full min-w-[520px] text-[13px]">
              <thead className="sticky top-0 bg-raised text-left text-[12px] text-ink-3">
                <tr>
                  <th className="px-3 py-2 font-medium">Invoice no.</th>
                  <th className="px-3 py-2 font-medium">Due</th>
                  <th className="px-3 py-2 text-right font-medium">Open</th>
                  <th className="w-40 px-3 py-2 text-right font-medium">Receive</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {fields.map((f, i) => {
                  const invoice = rows.find((r) => r.docId === f.invoiceId);
                  return (
                    <tr key={f.id} data-testid="receipt-bill">
                      <td className="px-3 py-1.5 font-mono">{f.docNo}</td>
                      <td className="px-3 py-1.5 tabular-nums text-ink-2">{formatDate(invoice?.dueDate)}</td>
                      <td className="px-3 py-1.5 text-right tabular-nums">{formatMoney(f.open)}</td>
                      <td className="px-3 py-1.5">
                        <Input inputMode="decimal" autoComplete="off" aria-label={`Amount received for invoice ${f.docNo}`} aria-invalid={Boolean(errors.allocations?.[i]?.amount)} className="text-right tabular-nums" {...form.register(`allocations.${i}.amount`)} />
                        {errors.allocations?.[i]?.amount && <p role="alert" className="mt-1 text-right text-[12px] text-critical">{errors.allocations[i]?.amount?.message}</p>}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
        {(invoices.data?.totalItems ?? 0) > OPEN_INVOICES_SIZE && <p className="text-[12px] text-ink-3">Showing the {OPEN_INVOICES_SIZE} oldest open invoices.</p>}
        {errors.allocations?.message && <p role="alert" className="text-[12px] text-critical">{errors.allocations.message}</p>}
      </section>

      <dl className="grid grid-cols-3 gap-3 rounded-tile bg-hover px-3 py-2.5 text-[13px]" data-testid="receipt-totals">
        <Total label="Receipt" value={formatMoney(safeAmount(amount))} />
        <Total label="Allocated to invoices" value={formatMoney(totals.allocated)} />
        <Total label="On account" value={formatMoney(totals.onAccount)} warn={totals.over} />
      </dl>

      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <DialogClose asChild>
          <Button type="button" variant="outline">Cancel</Button>
        </DialogClose>
        <Button type="submit" data-testid="receipt-review-button" disabled={modes.length === 0}>
          Review receipt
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
