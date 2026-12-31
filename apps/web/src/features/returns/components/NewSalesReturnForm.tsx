"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { d, fixed } from "@marunthagam/billing-engine";
import { isApiError, type ReturnableInvoiceDetail, type SalesReturnDetail, type SalesReturnOptions } from "@marunthagam/api-client";
import { Button, Callout, Card, ConfirmDialog, Field, Input, Select, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { SALES_RETURN_QTY_PATTERN, isUnreturned, salesReturnFormFor, type SalesReturnForm, type SalesReturnValues } from "@marunthagam/validation";
import { setupNeedOf, type SetupNeed, SetupNotice } from "@/components/SetupFix";
import { DocumentForm, countProblems } from "@/components/DocumentForm";
import { DocumentLines } from "@/components/DocumentLines";
import { DocumentTotals } from "@/components/DocumentTotals";
import { LinesTable } from "@/components/LinesTable";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useCreateSalesReturn, useUpdateSalesReturn } from "../salesReturnQueries";
import { SALES_RETURNS_HREF, customerLabel, estimatedLineRefund, estimatedRefundTotal, plainNumber, restockChoiceLabel, salesReturnErrorMessage, salesReturnHref } from "../salesReturnUtils";

const header = (last: string) => (
  <>
    Sales /{" "}
    <Link href={SALES_RETURNS_HREF} className="hover:text-ink">
      Sales returns
    </Link>{" "}
    / {last}
  </>
);

/** What this draft holds itself is free again while it is changed. */
const withoutOwn = (detail: ReturnableInvoiceDetail, own: SalesReturnDetail | undefined) =>
  (detail.lines ?? []).map((l) => {
    const mine = own?.lines?.find((x) => x.salesLineId === l.salesLineId)?.qty;
    return mine ? { ...l, returnedQty: fixed(d(l.returnedQty ?? "0").minus(mine), 4), returnableQty: fixed(d(l.returnableQty ?? "0").plus(mine), 4) } : l;
  });

type Props = { /** A saved draft to change; its invoice stays. */ editing?: SalesReturnDetail; options: SalesReturnOptions; detail: ReturnableInvoiceDetail; /** Goods for goods (POS-12): once posted, the value pays for the next bill. */ exchange?: boolean; onChangeInvoice: () => void };

/**
 * Step 2 of a new sales return: every line of the chosen invoice with what was sold, already returned and can still come
 * back, a quantity (blank or 0 = not returned, never more than can still be returned) and what happens to the stock. The
 * estimate is exact decimal maths from the invoice rate and GST; the API sets the real amounts when the return is posted,
 * so this only saves a draft, or changes one (`editing`). Ctrl+Enter saves, Esc leaves. Lists and limits come from the API.
 */
export function NewSalesReturnForm({ editing, options, detail, exchange = false, onChangeInvoice }: Props) {
  const router = useRouter();
  const invoice = detail.invoice ?? {};
  const invoiceLines = useMemo(() => withoutOwn(detail, editing), [detail, editing]);
  const reasons = options.reasons ?? [];
  const restockStates = options.restockStates ?? [];
  const maxLines = options.maxLines ?? 200;
  const notesMax = options.notesMaxLength ?? 500;
  const defaultRestock = restockStates.includes("PENDING") ? "PENDING" : (restockStates[0] ?? "");
  const schema = useMemo(() => salesReturnFormFor({ maxLines, notesMaxLength: notesMax }), [maxLines, notesMax]);
  const form = useForm<SalesReturnForm, unknown, SalesReturnValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      salesInvoiceId: invoice.id ?? "",
      reasonCode: editing?.reasonCode ?? "",
      notes: editing?.notes ?? "",
      lines: invoiceLines.map((l) => {
        const was = editing?.lines?.find((x) => x.salesLineId === l.salesLineId);
        return { salesLineId: l.salesLineId ?? "", itemName: l.itemName ?? "", batchNo: l.batchNo ?? "", returnableQty: l.returnableQty ?? "0", qty: plainNumber(was?.qty), restockState: was?.restockState ?? defaultRestock };
      }),
    },
  });
  const { fields } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting, isDirty } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });

  const create = useCreateSalesReturn();
  const update = useUpdateSalesReturn();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [setupNeed, setSetupNeed] = useState<SetupNeed>("numbering");
  const [leaving, setLeaving] = useState<"list" | "invoice" | null>(null);
  const back = editing ? salesReturnHref(editing.id ?? "") : SALES_RETURNS_HREF;
  const [saved, setSaved] = useState<SalesReturnDetail | null>(null);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    // The request holds only the lines with a quantity; `sent` remembers where each one sat on the form for field errors.
    const sent = v.lines.map((l, i) => ({ l, i })).filter(({ l }) => !isUnreturned(l.qty));
    try {
      const body = { reasonCode: v.reasonCode, notes: v.notes.trim() || undefined, lines: sent.map(({ l }) => ({ salesLineId: l.salesLineId, qty: l.qty, restockState: l.restockState })) };
      if (editing) {
        const changed = await update.mutateAsync({ id: editing.id ?? "", version: editing.version ?? 0, body });
        toast.success(`Draft return ${changed.returnNo} changed.`);
        return router.push(back);
      }
      const result = await create.mutateAsync({ body: { salesInvoiceId: v.salesInvoiceId, ...body }, idempotencyKey: key.get() });
      key.reset();
      toast.success(`Draft return ${result.returnNo} saved.`);
      setSaved(result);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't save the return. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      const missing = setupNeedOf(e);
      if (missing) {
        setSetupNeed(missing);
        return setSeriesError(salesReturnErrorMessage(e, "Numbering for sales returns isn't set up."));
      }
      const place = (field: string, message: string) => {
        const m = /^lines(?:\[|\.)(\d+)\]?\.(\w+)$/.exec(field);
        const at = m ? sent[Number(m[1])]?.i : undefined;
        const name = (m && at !== undefined ? `lines.${at}.${m[2] === "salesLineId" ? "qty" : m[2]}` : field === "reasonCode" || field === "notes" || field === "lines" ? field : "") as Path<SalesReturnForm> | "";
        if (!name) return false;
        form.setError(name, { type: "server", message });
        return true;
      };
      let placed = false;
      for (const fe of e.fieldErrors) placed = place(fe.field, fe.message ?? "Check this field.") || placed;
      const field = typeof e.problem.field === "string" ? e.problem.field : undefined;
      if (field && place(field, salesReturnErrorMessage(e, "Check this field."))) return;
      setFormError(placed ? "Some details need a fix. Check the highlighted fields." : salesReturnErrorMessage(e, "Couldn't save the return. Try again."));
    }
  });

  useGridShortcuts({ save: () => void onSubmit() }, !saved && !leaving && !isSubmitting);

  if (saved) {
    return (
      <div className="flex flex-col gap-5" data-testid="srn-saved">
        <Callout tone="success" title={`Draft return ${saved.returnNo} saved`}>
          <span data-testid="srn-saved-no">{saved.returnNo}</span> is a draft against invoice {invoice.docNo}. Stock has not moved and no credit note is raised. Open it to inspect and post it.
        </Callout>
        <div className="flex flex-wrap gap-2">
          <Link href={`${salesReturnHref(saved.id ?? "")}${exchange ? "&exchange=1" : ""}`} className="inline-flex h-9 items-center rounded-ctl bg-accent px-4 text-[13.5px] font-medium text-paper hover:opacity-90 pointer-coarse:h-10" data-testid="srn-open">
            {exchange ? "Post it and start the new bill" : "Open this return"}
          </Link>
          <Link href={SALES_RETURNS_HREF} className="inline-flex h-9 items-center rounded-ctl border border-line px-4 text-[13.5px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="srn-saved-link">
            View in sales returns
          </Link>
          <Button type="button" variant="outline" onClick={onChangeInvoice} data-testid="srn-another">
            Make another return
          </Button>
        </div>
      </div>
    );
  }

  const nothingLeft = (i: number) => !/[1-9]/.test(invoiceLines[i]?.returnableQty ?? "0");
  // The inspection decides the stock of a line it has seen, not this form.
  const was = (i: number) => editing?.lines?.find((x) => x.salesLineId === invoiceLines[i]?.salesLineId);
  const inspected = (i: number) => was(i)?.inspectionResult;
  const sameQty = (i: number) => plainNumber(was(i)?.qty) === (SALES_RETURN_QTY_PATTERN.test(lines?.[i]?.qty?.trim() ?? "") ? plainNumber(lines?.[i]?.qty?.trim()) : "");
  const estimates = invoiceLines.map((l, i) => estimatedLineRefund(lines?.[i]?.qty ?? "", l.rate, l.gstRate));
  const total = estimatedRefundTotal(estimates);
  const returning = (lines ?? []).filter((l) => !isUnreturned(l.qty ?? "")).length;
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const leave = (to: "list" | "invoice") => (isDirty ? setLeaving(to) : to === "list" ? router.push(back) : onChangeInvoice());

  return (
    <>
      <DocumentForm
        eyebrow={header(editing?.returnNo ?? "New")}
        title={editing ? `Edit ${editing.returnNo}` : exchange ? "Exchange goods" : "Create sales return"}
        onSubmit={(e) => void onSubmit(e)}
        onCancel={() => leave("list")}
        submitLabel={editing ? "Save changes" : "Save as draft"}
        saving={isSubmitting}
        dirty={isDirty}
        problems={countProblems(errors)}
        keys="Enter next cell · ↑ ↓ line"
        error={formError}
        data-testid="srn-form"
      >
        {seriesError && (
          <SetupNotice tone="critical" title={setupNeed === "numbering" ? "Numbering isn't set up" : "One thing is missing"} need={setupNeed} branchId={invoice.branchId} onAdded={() => setSeriesError(null)}>
            <span data-testid="srn-series-error">{seriesError}</span>
          </SetupNotice>
        )}

        <Card className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4">
          <div className="flex min-w-0 flex-col gap-1.5 sm:col-span-2 xl:col-span-3" data-testid="srn-invoice">
            <span className="text-[12.5px] font-medium text-ink-2">Invoice</span>
            <div className="flex min-h-9 items-center justify-between gap-2 rounded-ctl pr-1 pl-3 shadow-[inset_0_0_0_1px_var(--line-2)]">
              <span className="min-w-0 truncate font-mono text-[14px] font-medium text-ink">{invoice.docNo}</span>
              {!editing && <Button type="button" variant="ghost" size="sm" onClick={() => leave("invoice")}>Change invoice</Button>}
            </div>
            <span className="text-[12.5px] text-ink-3">
              {[customerLabel(invoice.customerName), invoice.docDate ? formatDate(invoice.docDate) : null, invoice.branchName, invoice.grandTotal ? formatMoney(invoice.grandTotal) : null].filter(Boolean).join(" · ")}
            </span>
          </div>
            <Field label="Reason" error={errors.reasonCode?.message} required>
              <Controller control={form.control} name="reasonCode" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={reasons.map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder="Choose" />} />
            </Field>
        </Card>

        <DocumentLines
          heading="What is coming back"
          count={`${returning} of ${fields.length} lines returning (up to ${maxLines})`}
          note="Leave the quantity blank or 0 for a line that is not returned."
          empty={fields.length === 0 ? { title: "This invoice has no lines to return." } : undefined}
          error={linesError && <span data-testid="srn-lines-error">{linesError}</span>}
        >
          <LinesTable
            label="Invoice lines"
            data-testid="srn-lines"
            rowTestId="srn-line"
            rows={fields}
            getKey={(f) => f.id}
            columns={[
              {
                key: "item",
                header: "Item",
                cell: (f, i) => {
                  const l = invoiceLines[i];
                  return (
                    <>
                      <span className="block">{f.itemName}</span>
                      <span className="block text-[12px] font-normal text-ink-3">
                        Batch <span className="font-mono">{f.batchNo || "—"}</span>
                        {l?.expiryDate ? ` · expires ${formatDate(l.expiryDate)}` : ""} · Rate {formatMoney(l?.rate ?? "0")}
                        {l?.gstRate && /[1-9]/.test(l.gstRate) ? ` + ${plainNumber(l.gstRate)}% GST` : ""}
                      </span>
                      <span className="block text-[12px] font-normal text-ink-3" data-testid="srn-line-figures">
                        Sold {plainNumber(l?.soldQty)} · Already returned {plainNumber(l?.returnedQty)} · <span className="font-medium text-ink-2">Can return {plainNumber(l?.returnableQty ?? "0")}</span>
                      </span>
                    </>
                  );
                },
              },
              {
                key: "qty",
                header: "Quantity",
                numeric: true,
                cell: (f, i) => {
                  const message = errors.lines?.[i]?.qty?.message;
                  return (
                    <>
                      <Input inputMode="decimal" autoComplete="off" disabled={nothingLeft(i)} aria-label={`Quantity of ${f.itemName}`} aria-invalid={message ? true : undefined} className="w-24 text-right" {...form.register(`lines.${i}.qty`)} data-testid="srn-qty" />
                      {message ? <p role="alert" className="mt-1 font-sans text-[12px] text-critical">{message}</p> : nothingLeft(i) && <p className="mt-1 font-sans text-[12px] text-ink-3">Nothing left to return</p>}
                    </>
                  );
                },
              },
              {
                key: "stock",
                header: "Stock",
                cell: (f, i) => (
                  <>
                    <Controller
                      control={form.control}
                      name={`lines.${i}.restockState`}
                      render={({ field }) => (
                        <Select value={field.value} onValueChange={field.onChange} options={restockStates.map((s) => ({ value: s, label: restockChoiceLabel(s) }))} disabled={nothingLeft(i) || Boolean(inspected(i))} aria-label={`Stock for ${f.itemName}`} className="min-w-40" />
                      )}
                    />
                    {inspected(i) && (
                      <p className="mt-1 text-[12px] text-ink-3" data-testid="srn-inspected">
                        {sameQty(i) ? "Set by the inspection." : "Another quantity: it will be inspected again."}
                      </p>
                    )}
                    {errors.lines?.[i]?.restockState?.message && <p role="alert" className="mt-1 text-[12px] text-critical">{errors.lines[i]?.restockState?.message}</p>}
                  </>
                ),
              },
              { key: "amount", header: "Estimate", numeric: true, cell: (_, i) => <span className="font-medium" data-testid="srn-amount">{estimates[i] ? formatMoney(estimates[i]) : "—"}</span> },
            ]}
          />
        </DocumentLines>

        <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_400px]">
          <Card>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="srn-notes" />
          </Field>
          </Card>
          <DocumentTotals label="Estimated refund" value={formatMoney(total)} valueTestId="srn-total" note="Estimated refund: quantity x rate plus GST. Final amounts are set when the return is posted." noteTestId="srn-estimate-note" />
        </div>
        <p className="text-[12.5px] text-ink-3" data-testid="srn-draft-note">
          {editing ? "This return stays a draft." : "This saves a draft."} Stock and the credit note are not touched until the return is posted. {editing ? "The invoice, the number, the date and the branch stay as they are." : "A draft can be changed until it is posted."}
        </p>
      </DocumentForm>
      <ConfirmDialog
        open={leaving !== null}
        onOpenChange={(open) => !open && setLeaving(null)}
        title="Leave without saving?"
        description={editing ? "Your changes are not saved. The return stays as it was." : "The return you started is not saved. It will be lost."}
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => (leaving === "invoice" ? onChangeInvoice() : router.push(back))}
      />
    </>
  );
}
