"use client";

import { useMemo, useRef, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError, type CustomerReceiptOptions } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, EmptyState, Field, Input, ReportPage, Select, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { customerReceiptFormFor, type CustomerReceiptForm, type CustomerReceiptValues } from "@marunthagam/validation";
import { useCustomers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { COLLECT, receiptShareText, whatsappHref } from "../collect";
import { useCollectionCustomers, useCollectionInvoices, useCustomerReceipt, useCustomerReceipts, useReceiptOptions, useRecordReceipt } from "../receiptQueries";
import { RECEIPT_MANAGE, allocateOldestFirst, receiptProblem, receiptTotals } from "../receiptUtils";

type Customer = { id: string; name: string; detail?: string };
const CARD = "rounded-card shadow-[inset_0_0_0_1px_var(--line)]";

/**
 * Collect payments (MOB-03), phone first: pick a retailer, tick what they pay against their open invoices, record one
 * receipt (the same /customer-receipts API as the office, with an Idempotency-Key) and share it. A field login
 * (payment.collection.record) sees only its own salesman's customers and its own receipts; the API enforces it.
 */
export function CollectScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has(COLLECT);
  const options = useReceiptOptions(allowed);
  const [customer, setCustomer] = useState<Customer | null>(null);
  const [receiptId, setReceiptId] = useState<string | null>(null);
  const restart = () => {
    setCustomer(null);
    setReceiptId(null);
  };

  let body;
  if (permissions.isPending) body = <Skeleton className="h-48" />;
  else if (!allowed) body = <Callout tone="warning">You don&rsquo;t have permission to collect payments. Ask the business owner if you need it.</Callout>;
  else if (options.isError) body = <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>{problemMessage(options.error, "Couldn’t load the collection form.")}</Callout>;
  else if (!options.data) body = <Skeleton className="h-48" />;
  else if (receiptId) body = <Receipt id={receiptId} businessName={options.data.businessName} onDone={restart} />;
  else if (customer) body = <CollectForm key={customer.id} customer={customer} options={options.data} onBack={restart} onRecorded={setReceiptId} />;
  else
    body = (
      <>
        {permissions.has(RECEIPT_MANAGE) ? <OfficeCustomers onPick={setCustomer} /> : <OwnCustomers onPick={setCustomer} />}
        <TodaysReceipts today={options.data.today ?? ""} onOpen={setReceiptId} />
      </>
    );

  return (
    <ReportPage eyebrow="Wholesale" title="Collect payments" description="Take a retailer’s payment against their invoices and share the receipt.">
      <div className="mx-auto flex w-full max-w-[560px] flex-col gap-4">{body}</div>
    </ReportPage>
  );
}

/** Office staff search every customer; a field login picks from its own list. */
function OfficeCustomers({ onPick }: { onPick: (c: Customer) => void }) {
  const [text, setText] = useState("");
  const q = useDebouncedValue(text).trim();
  const list = useCustomers({ q: q.length >= 2 ? q : undefined, active: true }, 0);
  const rows = (list.data?.items ?? []).map((c) => ({ id: c.id ?? "", name: c.name ?? "", detail: c.phone ?? c.code }));
  return <CustomerList text={text} onText={setText} rows={rows} query={list} emptyText={q ? "No customer matches." : "No customers yet."} onPick={onPick} />;
}

function OwnCustomers({ onPick }: { onPick: (c: Customer) => void }) {
  const [text, setText] = useState("");
  const q = text.trim().toLowerCase();
  const list = useCollectionCustomers(true);
  const rows = (list.data ?? []).filter((c) => (c.name ?? "").toLowerCase().includes(q)).map((c) => ({ id: c.id ?? "", name: c.name ?? "", detail: [c.route, c.phone].filter(Boolean).join(" · ") }));
  return <CustomerList text={text} onText={setText} rows={rows} query={list} emptyText={q ? "No customer matches." : "No customers are on your list. Ask the office to link your login to a salesman and put customers on it."} onPick={onPick} />;
}

type ListProps = { text: string; onText: (t: string) => void; rows: Customer[]; query: { isError: boolean; isPending: boolean; error: unknown }; emptyText: string; onPick: (c: Customer) => void };

function CustomerList({ text, onText, rows, query, emptyText, onPick }: ListProps) {
  return (
    <section className="flex flex-col gap-3" aria-label="Choose the customer">
      <Field label="Customer">
        <Input type="search" value={text} onChange={(e) => onText(e.target.value)} placeholder="Search a customer" autoComplete="off" data-testid="collect-search" />
      </Field>
      {query.isError ? (
        <Callout tone="critical">{problemMessage(query.error, "Couldn’t load the customers.")}</Callout>
      ) : query.isPending ? (
        <Skeleton className="h-32" />
      ) : rows.length === 0 ? (
        <EmptyState title={emptyText} />
      ) : (
        <ul className={`flex flex-col divide-y divide-line ${CARD}`} data-testid="collect-customers">
          {rows.map((c) => (
            <li key={c.id}>
              <Button type="button" variant="ghost" className="h-auto w-full flex-col items-start gap-0.5 px-3 py-3 text-left" onClick={() => onPick(c)}>
                <span className="text-[13.5px] text-ink">{c.name}</span>
                {c.detail && <span className="text-[12px] text-ink-3">{c.detail}</span>}
              </Button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function TodaysReceipts({ today, onOpen }: { today: string; onOpen: (id: string) => void }) {
  const q = useCustomerReceipts({ from: today, to: today }, 0);
  const rows = q.data?.items ?? [];
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t load today’s receipts.")}</Callout>;
  if (rows.length === 0) return null;
  return (
    <section className="flex flex-col gap-2" aria-label="Today’s receipts">
      <h2 className="text-[13px] font-medium text-ink">Today’s receipts</h2>
      <ul className={`flex flex-col divide-y divide-line ${CARD}`} data-testid="collect-today">
        {rows.map((r) => (
          <li key={r.id}>
            <Button type="button" variant="ghost" className="h-auto w-full justify-between gap-3 px-3 py-3 text-left" onClick={() => onOpen(r.id ?? "")}>
              <span className="min-w-0">
                <span className="block truncate text-ink">{r.customerName}</span>
                <span className="block font-mono text-[12px] text-ink-3">{r.docNo}{r.status === "REVERSED" ? " · Reversed" : ""}</span>
              </span>
              <span className="shrink-0 tabular-nums text-ink">{formatMoney(r.amount)}</span>
            </Button>
          </li>
        ))}
      </ul>
    </section>
  );
}

function CollectForm({ customer, options, onBack, onRecorded }: { customer: Customer; options: CustomerReceiptOptions; onBack: () => void; onRecorded: (id: string) => void }) {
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
        chequeModeCodes: (options.modes ?? []).filter((m) => m.cheque).map((m) => m.code ?? ""),
      }),
    [options, limits, chequeConfigured],
  );
  const form = useForm<CustomerReceiptForm, unknown, CustomerReceiptValues>({
    resolver: zodResolver(schema),
    defaultValues: { customerId: customer.id, branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", receiptDate: options.today ?? "", amount: "", modeCode: modes.length === 1 ? (modes[0]?.code ?? "") : "", reference: "", chequeNo: "", chequeDate: "", chequeBank: "", allocations: [] },
  });
  const { errors } = form.formState;
  const record = useRecordReceipt();
  const idem = useIdempotencyKey();
  const sentBody = useRef<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const [review, setReview] = useState<CustomerReceiptValues | null>(null);

  const branchId = form.watch("branchId");
  const invoices = useCollectionInvoices(customer.id, branchId);
  const rows = invoices.data ?? [];
  // What is typed against each invoice, by invoice id (empty = not paying it now).
  const [paying, setPaying] = useState<Record<string, string>>({});
  const amount = form.watch("amount");
  const allocations = rows.map((r) => ({ invoiceId: r.invoiceId ?? "", docNo: r.docNo ?? "", open: r.open ?? "0", amount: paying[r.invoiceId ?? ""] ?? "" }));
  const totals = receiptTotals(amount, allocations);
  const mode = modes.find((m) => m.code === form.watch("modeCode"));
  const showCheque = chequeConfigured && Boolean(mode?.cheque);

  const toReview = (e: React.FormEvent) => {
    e.preventDefault();
    setFormError(null);
    form.setValue("allocations", allocations);
    void form.handleSubmit(setReview)(e);
  };

  const send = async (v: CustomerReceiptValues) => {
    const cheque = v.chequeNo && v.chequeDate && v.chequeBank;
    const body = {
      customerId: v.customerId,
      branchId: v.branchId,
      receiptDate: v.receiptDate,
      amount: v.amount,
      modeCode: v.modeCode,
      ...(v.reference ? { reference: v.reference } : {}),
      ...(cheque ? { chequeNo: v.chequeNo, chequeDate: v.chequeDate, chequeBank: v.chequeBank } : {}),
      allocations: v.allocations.filter((a) => a.amount !== "").map((a) => ({ invoiceId: a.invoiceId, amount: a.amount })),
    };
    // The same submission keeps its key, so a retry after a lost signal never records it twice.
    const json = JSON.stringify(body);
    if (sentBody.current !== null && sentBody.current !== json) idem.reset();
    sentBody.current = json;
    try {
      const done = await record.mutateAsync({ body, idempotencyKey: idem.get() });
      idem.reset();
      toast.success(`Receipt ${done.docNo ?? ""} recorded.`);
      onRecorded(done.id ?? "");
    } catch (e) {
      if (isApiError(e) && e.status < 500 && e.code !== "NETWORK_ERROR") idem.reset();
      setReview(null);
      const message = isApiError(e) && e.fieldErrors.length > 0 ? applyApiError(e, form.setError, {}) : isApiError(e) ? receiptProblem(e.code, e.detail) : null;
      setFormError(message ?? problemMessage(e, "Couldn’t record the receipt."));
      if (isApiError(e) && (e.code === "RECEIPT_ALLOCATION_EXCEEDS_OPEN" || e.code === "RECEIPT_INVOICE_INVALID")) void invoices.refetch();
    }
  };

  if (review) {
    const settled = review.allocations.filter((a) => a.amount !== "");
    return (
      <div className="flex flex-col gap-4" data-testid="collect-review">
        <Callout tone="warning" title="Check before you record">
          <strong>{formatMoney(review.amount)}</strong> from <strong>{customer.name}</strong> by {mode?.name}, dated {formatDate(review.receiptDate)}. A receipt can&rsquo;t be edited; if it is wrong, the office reverses it.
        </Callout>
        <ul className={`flex flex-col divide-y divide-line text-[13px] ${CARD}`}>
          {settled.map((a) => (
            <li key={a.invoiceId} className="flex justify-between gap-3 px-3 py-2">
              <span className="font-mono text-ink">{a.docNo}</span>
              <span className="tabular-nums text-ink">{formatMoney(a.amount)}</span>
            </li>
          ))}
          <li className="flex justify-between gap-3 px-3 py-2">
            <span className="text-ink-3">On account</span>
            <span className="tabular-nums text-ink">{formatMoney(totals.onAccount)}</span>
          </li>
        </ul>
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button type="button" variant="outline" onClick={() => setReview(null)} disabled={record.isPending}>Back</Button>
          <Button type="button" autoFocus loading={record.isPending} onClick={() => void send(review)} data-testid="collect-confirm">Record receipt</Button>
        </div>
      </div>
    );
  }

  return (
    <form onSubmit={toReview} noValidate className="flex flex-col gap-4" data-testid="collect-form">
      <div className="flex items-center justify-between gap-3">
        <h2 className="min-w-0 truncate text-[15px] font-medium text-ink">{customer.name}</h2>
        <Button type="button" variant="outline" size="sm" onClick={onBack}>Change</Button>
      </div>
      {formError && <Callout tone="critical" data-testid="collect-error">{formError}</Callout>}
      {modes.length === 0 && <Callout tone="warning">No receipt modes are set up. Ask the owner to add them in Document masters, Payment modes.</Callout>}
      {branches.length === 0 && <Callout tone="warning">You are not assigned to a branch yet. Ask the owner to add you to one.</Callout>}
      {branches.length > 1 && (
        <Field label="Branch" required error={errors.branchId?.message}>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={(v) => { setPaying({}); field.onChange(v); }} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" />} />
        </Field>
      )}
      <Field label="Amount received" required error={errors.amount?.message}>
        <Input inputMode="decimal" autoComplete="off" placeholder="0.00" data-testid="collect-amount" {...form.register("amount")} />
      </Field>

      <section className="flex flex-col gap-2" aria-label="Open invoices">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-[13px] font-medium text-ink">Open invoices</h3>
          <Button type="button" variant="outline" size="sm" disabled={rows.length === 0} onClick={() => setPaying(allocateOldestFirst(allocations, /^\d+(\.\d{1,4})?$/.test(amount.trim()) ? amount.trim() : "0"))} data-testid="collect-oldest-first">
            Allocate oldest first
          </Button>
        </div>
        {!branchId ? (
          <p className="text-[12.5px] text-ink-3">Choose the branch to see the open invoices.</p>
        ) : invoices.isError ? (
          <Callout tone="critical" action={<Button type="button" variant="outline" size="sm" onClick={() => void invoices.refetch()}>Try again</Button>}>{problemMessage(invoices.error, "Couldn’t load the open invoices.")}</Callout>
        ) : invoices.isPending ? (
          <Skeleton className="h-20" />
        ) : rows.length === 0 ? (
          <p className="text-[12.5px] text-ink-3">No open invoices here. The money is kept on account.</p>
        ) : (
          <ul className={`flex flex-col divide-y divide-line ${CARD}`}>
            {rows.map((r, i) => (
              <li key={r.invoiceId} className="grid grid-cols-[minmax(0,1fr)_7.5rem] items-center gap-3 px-3 py-2 text-[13px]" data-testid="collect-invoice">
                <span className="min-w-0">
                  <span className="block font-mono text-ink">{r.docNo}</span>
                  <span className="block text-[12px] text-ink-3">{`${formatMoney(r.open)} due ${formatDate(r.dueDate)}`}</span>
                </span>
                <Input inputMode="decimal" autoComplete="off" className="text-right tabular-nums" aria-label={`Amount for invoice ${r.docNo}`} value={paying[r.invoiceId ?? ""] ?? ""} onChange={(e) => setPaying((p) => ({ ...p, [r.invoiceId ?? ""]: e.target.value }))} />
                {errors.allocations?.[i]?.amount && <p role="alert" className="col-span-2 text-right text-[12px] text-critical">{errors.allocations[i]?.amount?.message}</p>}
              </li>
            ))}
          </ul>
        )}
        {rows.length > 0 && <p className="text-[12.5px] text-ink-3" data-testid="collect-totals">{`${formatMoney(totals.allocated)} to invoices · ${formatMoney(totals.onAccount)} on account`}</p>}
        {errors.allocations?.message && <p role="alert" className="text-[12px] text-critical">{errors.allocations.message}</p>}
      </section>

      <Field label="Received by" required error={errors.modeCode?.message}>
        <Controller control={form.control} name="modeCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={modes.map((m) => ({ value: m.code ?? "", label: m.name ?? "" }))} placeholder="Choose a mode" />} />
      </Field>
      <Field label="Receipt date" required error={errors.receiptDate?.message}>
        <Controller control={form.control} name="receiptDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} max={options.today} />} />
      </Field>
      <Field label="Reference" optional error={errors.reference?.message} hint="A UTR or note.">
        <Input autoComplete="off" {...form.register("reference")} />
      </Field>
      {showCheque && (
        <div className="flex flex-col gap-3">
          <Field label="Cheque number" required error={errors.chequeNo?.message}><Input autoComplete="off" {...form.register("chequeNo")} /></Field>
          <Field label="Cheque date" required error={errors.chequeDate?.message}>
            <Controller control={form.control} name="chequeDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} />} />
          </Field>
          <Field label="Bank" required error={errors.chequeBank?.message}><Input autoComplete="off" {...form.register("chequeBank")} /></Field>
        </div>
      )}
      <Button type="submit" disabled={modes.length === 0 || branches.length === 0} data-testid="collect-review-button">Review receipt</Button>
    </form>
  );
}

/** The recorded receipt and how to send it: the phone's share sheet, else copy or WhatsApp. */
function Receipt({ id, businessName, onDone }: { id: string; businessName?: string; onDone: () => void }) {
  const q = useCustomerReceipt(id);
  const [fallback, setFallback] = useState(false);
  if (q.isError) return <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void q.refetch()}>Try again</Button>}>{problemMessage(q.error, "Couldn’t open this receipt.")}</Callout>;
  if (!q.data) return <Skeleton className="h-48" />;
  const text = receiptShareText(q.data, businessName);
  const share = async () => {
    if (!navigator.share) return setFallback(true);
    try {
      await navigator.share({ title: `Receipt ${q.data.docNo ?? ""}`, text });
    } catch (e) {
      // Closing the share sheet is not a failure.
      if (!(e instanceof DOMException && e.name === "AbortError")) setFallback(true);
    }
  };
  const copy = () => navigator.clipboard.writeText(text).then(() => toast.success("Receipt copied."), () => toast.error("Couldn’t copy. Select the text and copy it."));
  return (
    <div className="flex flex-col gap-4" data-testid="collect-receipt">
      <pre className={`whitespace-pre-wrap break-words p-3 font-sans text-[13px] text-ink ${CARD}`} data-testid="collect-receipt-text">{text}</pre>
      {fallback && (
        <div className="flex flex-wrap gap-2" data-testid="collect-share-fallback">
          <Button variant="outline" onClick={() => void copy()} data-testid="collect-copy">Copy</Button>
          <a href={whatsappHref(text)} target="_blank" rel="noopener noreferrer" className="self-center text-[13px] text-ink underline underline-offset-4">Send on WhatsApp</a>
        </div>
      )}
      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <Button variant="outline" onClick={onDone} data-testid="collect-next">Next collection</Button>
        <Button onClick={() => void share()} autoFocus data-testid="collect-share">Share receipt</Button>
      </div>
    </div>
  );
}
