"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { QuotationDetail, QuotationSummary } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, DataList, DatePicker, Field, Input, Pagination, ReportPage, SearchInput, Segmented, Select, Skeleton, Textarea, formatDate, formatMoney, type DataColumn, type Tint, formatCount, StatusText } from "@marunthagam/ui";
import { cancelQuotationForm, newQuotationFormFor, type QuotationLineForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { ItemPicker } from "@/features/catalog/components/ItemPicker";
import { searchTerm } from "@/features/catalog/utils";
import { PaymentDialog } from "@/features/pos/components/PaymentDialog";
import { PosCustomerPicker } from "@/features/pos/components/PosCustomerPicker";
import { SafetyDialog } from "@/features/pos/components/SafetyDialog";
import { usePosOptions, usePosSafety } from "@/features/pos/queries";
import { indiaToday } from "@/features/platform/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { QUOTATION_PAGE_SIZE, useCancelQuotation, useConvertQuotation, useCreateQuotation, useQuotation, useQuotationOptions, useQuotations } from "../queries";

const ANY = "ALL";
const STATUS: Record<string, { label: string; tint: Tint }> = { OPEN: { label: "Open", tint: "green" }, EXPIRED: { label: "Expired", tint: "amber" }, CONVERTED: { label: "Billed", tint: "blue" }, CANCELLED: { label: "Cancelled", tint: "slate" } };

/**
 * Quotations (/sales/quotations, POS-19): priced offers for a customer. A quotation is priced and taxed by the counter's engine when made,
 * stands until a date, reserves no stock and is not a tax document. It is never edited (cancel it and make another). "Convert to bill" posts a
 * real counter bill with the same medicines at today's price, tax and stock and the payments you take, and closes the quotation with the bill's
 * number. The API limits rows to the branches the person works at and checks every call.
 */
export function QuotationsScreen() {
  const permissions = usePermissions();
  const area = useDocEyebrow("Sales");
  const options = useQuotationOptions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("sales.quotation.view");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState(ANY);
  const [branch, setBranch] = useState(ANY);
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [opened, setOpened] = useState<string | null>(null);
  const list = useQuotations({ status: status === ANY ? undefined : status, branchId: branch === ANY ? undefined : branch, q }, page, !denied);
  const nAll = useQuotations({}, 0, !denied);
  const nOpen = useQuotations({ status: "OPEN" }, 0, !denied);
  const nExpired = useQuotations({ status: "EXPIRED" }, 0, !denied);
  const nConverted = useQuotations({ status: "CONVERTED" }, 0, !denied);
  const nCancelled = useQuotations({ status: "CANCELLED" }, 0, !denied);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, OPEN: nOpen.data?.totalItems, EXPIRED: nExpired.data?.totalItems, CONVERTED: nConverted.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const header = { eyebrow: area, title: "Quotations" };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see quotations. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const columns: DataColumn<QuotationSummary>[] = [
    { id: "no", header: "Quotation", track: "130px", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0 font-mono text-[13px]" onClick={() => setOpened(r.id ?? null)} data-testid="quote-open">{r.docNo}</Button> },
    { id: "customer", header: "Customer", track: "minmax(0,1.5fr)", className: "truncate text-ink-2", cell: (r) => r.customerName ?? "Walk-in" },
    { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => r.branchName },
    { id: "valid", header: "Valid until", track: "120px", className: "text-ink-2", cell: (r) => formatDate(r.validUntil ?? "") },
    { id: "total", header: "Total", track: "120px", className: "text-right tabular-nums font-medium", cell: (r) => formatMoney(r.grandTotal) },
    { id: "status", header: "Status", track: "110px", cell: (r) => <StatusBadge status={r.status} /> },
  ];
  const stacked = (r: QuotationSummary) => (
    <>
      <span className="flex min-w-0 items-center gap-2"><Button variant="link" size="sm" className="h-auto p-0 font-mono text-[13px]" onClick={() => setOpened(r.id ?? null)}>{r.docNo}</Button><StatusBadge status={r.status} /></span>
      <span className="text-[12.5px] text-ink-2">{r.customerName ?? "Walk-in"} · {r.branchName}</span>
      <span className="text-[12px] tabular-nums text-ink-3">{formatMoney(r.grandTotal)} · valid until {formatDate(r.validUntil ?? "")}</span>
    </>
  );
  return (
    <ReportPage
      {...header}
      actions={options.data?.canManage ? <NewButton onClick={() => setCreating(true)} data-testid="quote-new">New quotation</NewButton> : undefined}
      figures={[
        { label: "Open", value: formatCount(counts.OPEN ?? 0), hint: "can be billed" },
        { label: "Expired", value: formatCount(counts.EXPIRED ?? 0), hint: "past their date" },
        { label: "Billed", value: formatCount(counts.CONVERTED ?? 0), hint: "turned into a bill" },
        { label: "All quotations", value: formatCount(counts.ALL ?? 0), hint: "your branches" },
      ]}
      filters={
        <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center" data-testid="quote-filters">
          <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search number or customer" label="Search quotations" data-testid="quote-search" />
          {(options.data?.branches?.length ?? 0) > 1 && (
            <Select value={branch} onValueChange={reset(setBranch)} options={[{ value: ANY, label: "All branches" }, ...(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))]} className="sm:w-52" aria-label="Branch" />
          )}
          <Segmented aria-label="Status" value={status} onValueChange={reset(setStatus)} options={[{ value: ANY, label: "All", count: counts.ALL }, ...Object.entries(STATUS).map(([value, s]) => ({ value, label: s.label, count: counts[value] }))]} />
        </div>
      }
      footer={<Pagination page={page} size={QUOTATION_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="quotations" />}
    >
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the quotations.")}</Callout>
      ) : (
        <DataList items={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={stacked} loading={list.isPending} emptyTitle={q || status !== ANY || branch !== ANY ? "No quotation matches." : "No quotations yet."} data-testid="quote-list" />
      )}
      <FormSheet open={creating} title="New quotation" onClose={() => setCreating(false)}>
        <NewQuotationForm onDone={(id) => { setCreating(false); setOpened(id); }} />
      </FormSheet>
      <FormSheet open={opened !== null} title="Quotation" onClose={() => setOpened(null)}>
        {opened && <QuotationSheet id={opened} canManage={options.data?.canManage ?? false} />}
      </FormSheet>
    </ReportPage>
  );
}

function StatusBadge({ status }: { status: string | undefined }) {
  const s = STATUS[status ?? ""];
  return <StatusText tint={s?.tint ?? "slate"}>{s?.label ?? status}</StatusText>;
}

type Row = QuotationLineForm & { id: string; name: string };

/** Make a quotation: branch, an optional customer, the medicines with quantity and discount, a valid-until date and notes. The prices come back from the counter's engine. */
function NewQuotationForm({ onDone }: { onDone: (id: string) => void }) {
  const options = useQuotationOptions();
  const create = useCreateQuotation();
  const key = useIdempotencyKey();
  const today = indiaToday();
  const [formError, setFormError] = useState<string | null>(null);
  const [rows, setRows] = useState<Row[]>([]);
  const [customer, setCustomer] = useState<{ id: string; name: string } | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const only = options.data?.branches?.length === 1 ? options.data.branches[0]?.id : undefined;
  const form = useForm({ values: { branchId: only ?? "", customerName: "", notes: "", validUntil: "", billDiscountPct: "" } });
  const schema = newQuotationFormFor(today, options.data?.maxValidityDays, options.data?.maxLines);
  const [submitting, setSubmitting] = useState(false);

  const submit = form.handleSubmit(async (v) => {
    setFormError(null);
    const check = schema.safeParse({ ...v, lines: rows.map(({ itemId, qty, discountPct }) => ({ itemId, qty, discountPct })) });
    if (!check.success) {
      setErrors(Object.fromEntries(check.error.issues.map((i) => [i.path.join("."), i.message])));
      return;
    }
    setErrors({});
    setSubmitting(true);
    try {
      const d = await create.mutateAsync({
        body: { branchId: v.branchId, partyId: customer?.id, customerName: customer ? undefined : v.customerName.trim() || undefined, notes: v.notes.trim() || undefined, validUntil: v.validUntil || undefined, billDiscountPct: v.billDiscountPct.trim() || undefined, lines: rows.map((r) => ({ itemId: r.itemId, qty: r.qty.trim(), discountPct: r.discountPct?.trim() || undefined })) },
        key: key.get(),
      });
      key.reset();
      toast.success(`Quotation ${d.docNo} made.`);
      onDone(d.id ?? "");
    } catch (e) {
      setFormError(problemMessage(e, "Couldn’t make the quotation.") ?? applyApiError(e, () => undefined, {}));
    } finally {
      setSubmitting(false);
    }
  });
  const setRow = (i: number, patch: Partial<Row>) => setRows((rs) => rs.map((r, n) => (n === i ? { ...r, ...patch } : r)));
  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-4" data-testid="quote-form">
      {formError && <Callout tone="critical" data-testid="quote-error">{formError}</Callout>}
      <Field label="Branch" error={errors.branchId} required>
        <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" data-testid="quote-branch" />} />
      </Field>
      <PosCustomerPicker onPick={setCustomer} />
      {!customer && (
        <Field label="Customer name" hint="Optional, when the customer isn't on the list." error={errors.customerName}>
          <Input maxLength={200} {...form.register("customerName")} data-testid="quote-customer" />
        </Field>
      )}
      <Field label="Add a medicine" error={errors.lines}>
        <ItemPicker value={null} onChange={(p) => { if (p) setRows((rs) => [...rs, { id: crypto.randomUUID(), itemId: p.id, name: p.name, qty: "1", discountPct: "" }]); }} testId="quote-item" />
      </Field>
      {rows.length > 0 && (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="quote-rows">
          {rows.map((r, i) => (
            <li key={r.id} className="grid grid-cols-[minmax(0,1fr)_4.5rem_4.5rem_auto] items-center gap-2 px-3 py-2 text-[13px]">
              <span className="truncate text-ink">{r.name}</span>
              <Input inputMode="decimal" className="text-right tabular-nums" aria-label={`Quantity of ${r.name}`} value={r.qty} onChange={(e) => setRow(i, { qty: e.target.value })} data-testid="quote-qty" />
              <Input inputMode="decimal" className="text-right tabular-nums" aria-label={`Discount percent of ${r.name}`} placeholder="Disc %" value={r.discountPct ?? ""} onChange={(e) => setRow(i, { discountPct: e.target.value })} />
              <Button type="button" variant="ghost" size="sm" aria-label={`Remove ${r.name}`} onClick={() => setRows((rs) => rs.filter((_, n) => n !== i))}>×</Button>
              {(errors[`lines.${i}.qty`] || errors[`lines.${i}.discountPct`]) && <span className="col-span-4 text-[12px] text-critical">{errors[`lines.${i}.qty`] ?? errors[`lines.${i}.discountPct`]}</span>}
            </li>
          ))}
        </ul>
      )}
      <Field label="Bill discount %" hint="Optional." error={errors.billDiscountPct}>
        <Input inputMode="decimal" {...form.register("billDiscountPct")} />
      </Field>
      <Field label="Valid until" hint={options.data ? `Leave empty for ${options.data.defaultValidityDays} days.` : undefined} error={errors.validUntil}>
        <Controller control={form.control} name="validUntil" render={({ field }) => <DatePicker value={field.value ?? ""} onChange={field.onChange} min={today} />} />
      </Field>
      <Field label="Notes" hint="Optional." error={errors.notes}>
        <Textarea rows={2} maxLength={300} {...form.register("notes")} />
      </Field>
      <div className="flex justify-end">
        <Button type="submit" loading={submitting} data-testid="quote-submit">Make the quotation</Button>
      </div>
    </form>
  );
}

/** One quotation with its priced lines. An open one can be billed (the counter's payment dialog) or cancelled with a reason. */
function QuotationSheet({ id, canManage }: { id: string; canManage: boolean }) {
  const q = useQuotation(id);
  const convert = useConvertQuotation();
  const cancel = useCancelQuotation();
  const pos = usePosOptions(canManage);
  const billKey = useIdempotencyKey();
  const [paying, setPaying] = useState(false);
  // CMP-13: billing a quotation is checked like a counter bill, so its warnings are read first.
  const [confirmed, setConfirmed] = useState<string[] | null>(null);
  const [checking, setChecking] = useState(false);
  const billed = q.data?.status === "OPEN" ? [...new Set((q.data.lines ?? []).map((l) => l.itemId ?? ""))].sort() : [];
  const safety = usePosSafety(q.data?.partyId ?? "", billed, canManage && pos.data !== undefined && pos.data.safetyMode !== "OFF");
  const warnings = safety.data?.warnings ?? [];
  const [payError, setPayError] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  const d: QuotationDetail | undefined = q.data;
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t open this quotation.")}</Callout>;
  if (!d) return <Skeleton className="h-48" />;
  const open = d.status === "OPEN";
  const pay = (payments: { tender: string; amount: string; reference?: string }[]) => {
    setPayError(null);
    convert.mutate({ id, version: d.version ?? 0, payments, safetyConfirmed: confirmed ?? undefined, key: billKey.get() }, {
      onSuccess: (r) => { billKey.reset(); setPaying(false); toast.success(r.priceChanged ? `Billed as ${r.invoiceNo}. Today's total is ${formatMoney(r.grandTotal)}, not the quoted ${formatMoney(d.grandTotal)}.` : `Billed as ${r.invoiceNo}.`); },
      onError: (e) => setPayError(problemMessage(e, "Couldn’t make the bill.")),
    });
  };
  const doCancel = () => {
    const check = cancelQuotationForm.safeParse({ reason });
    if (!check.success) return setReasonError(check.error.issues[0]?.message);
    cancel.mutate({ id, version: d.version ?? 0, reason: check.data.reason }, { onSuccess: () => { toast.success("Quotation cancelled."); setCancelling(false); setReason(""); }, onError: (e) => setReasonError(problemMessage(e, "Couldn’t cancel the quotation.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="quote-detail">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[13px] text-ink">{d.docNo}</span>
        <StatusBadge status={d.status} />
        <span className="text-[13px] text-ink-3">{`${d.customerName ?? "Walk-in"}, ${d.branchName}, valid until ${formatDate(d.validUntil ?? "")}`}</span>
      </div>
      {d.notes && <p className="text-[13px] text-ink-2">{d.notes}</p>}
      {d.cancelReason && <Callout tone="warning">{`Cancelled: ${d.cancelReason}`}</Callout>}
      {d.convertedDocNo && <Callout tone="success" data-testid="quote-billed">{`Billed as ${d.convertedDocNo}.`}</Callout>}
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="quote-lines">
        {(d.lines ?? []).map((l) => (
          <li key={l.lineNo} className="flex items-baseline justify-between gap-3 px-3 py-2 text-[13px]">
            <span className="min-w-0"><span className="block truncate text-ink">{l.itemName}</span><span className="text-[12px] text-ink-3">{`${l.qty} × ${formatMoney(l.rate)}${l.discountPct && l.discountPct !== "0" ? `, ${l.discountPct}% off` : ""}, GST ${l.gstRate}%`}</span></span>
            <span className="tabular-nums text-ink">{formatMoney(l.total)}</span>
          </li>
        ))}
      </ul>
      <dl className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1 text-[13px] tabular-nums" data-testid="quote-totals">
        <dt className="text-ink-3">Taxable</dt><dd className="text-right">{formatMoney(d.taxable)}</dd>
        <dt className="text-ink-3">GST</dt><dd className="text-right">{formatMoney(d.tax)}</dd>
        <dt className="font-medium text-ink">Total</dt><dd className="text-right font-medium text-ink">{formatMoney(d.grandTotal)}</dd>
      </dl>
      <p className="text-[12.5px] text-ink-3">The price and tax are as of {formatDate(d.docDate ?? "")}; billing uses today&rsquo;s price, tax and stock.</p>
      {open && canManage && (
        <div className="flex flex-wrap justify-end gap-2">
          <Button variant="ghost" onClick={() => { setReason(""); setReasonError(undefined); setCancelling(true); }} data-testid="quote-cancel">Cancel quotation</Button>
          <Button onClick={() => { setPayError(null); if (warnings.length > 0 && !confirmed) setChecking(true); else setPaying(true); }} disabled={!pos.data || safety.isLoading} data-testid="quote-convert">Convert to bill</Button>
        </div>
      )}
      {checking && (
        <SafetyDialog
          warnings={warnings}
          mayConfirm={Boolean(pos.data?.confirmSafety)}
          action="Confirm and take payment"
          onClose={() => setChecking(false)}
          onClosed={() => undefined}
          onConfirm={(keys) => { setConfirmed(keys); setChecking(false); setPaying(true); }}
        />
      )}
      {pos.data && (
        <PaymentDialog branchId={d.branchId} open={paying} onOpenChange={setPaying} onClosed={() => undefined} total={d.grandTotal ?? "0"} tenders={pos.data.tenders ?? []} hasCustomer={Boolean(d.partyId)} pending={convert.isPending} error={payError} onSave={pay} />
      )}
      <ConfirmDialog
        open={cancelling}
        onOpenChange={setCancelling}
        title={`Cancel ${d.docNo}?`}
        description={<Field label="Reason" error={reasonError}><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="quote-reason" /></Field>}
        confirmLabel="Cancel quotation"
        pending={cancel.isPending}
        onConfirm={doCancel}
      />
    </div>
  );
}
