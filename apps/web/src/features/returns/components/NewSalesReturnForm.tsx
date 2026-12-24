"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError, type ReturnableInvoiceDetail, type SalesReturnDetail, type SalesReturnOptions } from "@marunthagam/api-client";
import { Button, Callout, Card, ConfirmDialog, Field, FormPage, Input, Select, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { isUnreturned, salesReturnFormFor, type SalesReturnForm, type SalesReturnValues } from "@marunthagam/validation";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useCreateSalesReturn } from "../salesReturnQueries";
import { SALES_RETURNS_HREF, customerLabel, estimatedLineRefund, estimatedRefundTotal, plainNumber, restockChoiceLabel, salesReturnErrorMessage } from "../salesReturnUtils";

const NUMBER_SERIES_HREF = "/admin/number-series/";
const header = (
  <>
    Sales /{" "}
    <Link href={SALES_RETURNS_HREF} className="hover:text-ink">
      Sales returns
    </Link>{" "}
    / New
  </>
);

type Props = { options: SalesReturnOptions; detail: ReturnableInvoiceDetail; onChangeInvoice: () => void };

/**
 * Step 2 of a new sales return: every line of the chosen invoice with what was sold, already returned and can still come
 * back, a quantity (blank or 0 = not returned, never more than can still be returned) and what happens to the stock. The
 * estimate is exact decimal maths from the invoice rate and GST; the API sets the real amounts when the return is posted,
 * which is not built yet, so this only saves a draft. Ctrl+Enter saves, Esc leaves. Lists and limits come from the API.
 */
export function NewSalesReturnForm({ options, detail, onChangeInvoice }: Props) {
  const router = useRouter();
  const invoice = detail.invoice ?? {};
  const invoiceLines = useMemo(() => detail.lines ?? [], [detail.lines]);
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
      reasonCode: "",
      notes: "",
      lines: invoiceLines.map((l) => ({ salesLineId: l.salesLineId ?? "", itemName: l.itemName ?? "", batchNo: l.batchNo ?? "", returnableQty: l.returnableQty ?? "0", qty: "", restockState: defaultRestock })),
    },
  });
  const { fields } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting, isDirty } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });

  const create = useCreateSalesReturn();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState<"list" | "invoice" | null>(null);
  const [saved, setSaved] = useState<SalesReturnDetail | null>(null);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    // The request holds only the lines with a quantity; `sent` remembers where each one sat on the form for field errors.
    const sent = v.lines.map((l, i) => ({ l, i })).filter(({ l }) => !isUnreturned(l.qty));
    try {
      const result = await create.mutateAsync({
        body: { salesInvoiceId: v.salesInvoiceId, reasonCode: v.reasonCode, notes: v.notes.trim() || undefined, lines: sent.map(({ l }) => ({ salesLineId: l.salesLineId, qty: l.qty, restockState: l.restockState })) },
        idempotencyKey: key.get(),
      });
      key.reset();
      toast.success(`Draft return ${result.returnNo} saved.`);
      setSaved(result);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't save the return. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      if (e.code.startsWith("TENANCY_NUMBER_SERIES")) return setSeriesError(salesReturnErrorMessage(e, "Numbering for sales returns isn't set up."));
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

  if (saved) {
    return (
      <div className="flex flex-col gap-5" data-testid="srn-saved">
        <Callout tone="success" title={`Draft return ${saved.returnNo} saved`}>
          <span data-testid="srn-saved-no">{saved.returnNo}</span> is a draft against invoice {invoice.docNo}. Stock has not moved and no credit note is raised. Open it to inspect and post it.
        </Callout>
        <div className="flex flex-wrap gap-2">
          <Link href={SALES_RETURNS_HREF} className="inline-flex h-9 items-center rounded-ctl bg-accent px-4 text-[13.5px] font-medium text-paper hover:opacity-90 pointer-coarse:h-10" data-testid="srn-saved-link">
            View in sales returns
          </Link>
          <Button type="button" variant="outline" onClick={onChangeInvoice} data-testid="srn-another">
            Make another return
          </Button>
        </div>
      </div>
    );
  }

  const estimates = invoiceLines.map((l, i) => estimatedLineRefund(lines?.[i]?.qty ?? "", l.rate, l.gstRate));
  const total = estimatedRefundTotal(estimates);
  const returning = (lines ?? []).filter((l) => !isUnreturned(l.qty ?? "")).length;
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const leave = (to: "list" | "invoice") => (isDirty ? setLeaving(to) : to === "list" ? router.push(SALES_RETURNS_HREF) : onChangeInvoice());

  return (
    <>
      <FormPage
        eyebrow={header}
        title="Create sales return"
        description="Say how much of each line comes back. This saves a draft: stock and the credit note do not change yet."
        onSubmit={(e) => void onSubmit(e)}
        onCancel={() => leave("list")}
        submitLabel="Save as draft"
        saving={isSubmitting}
        error={formError}
        data-testid="srn-form"
      >
        {seriesError && (
          <Callout tone="critical" title="Numbering isn't set up">
            <span data-testid="srn-series-error">{seriesError}</span>{" "}
            <Link href={NUMBER_SERIES_HREF} className="underline">
              Open Number series
            </Link>
          </Callout>
        )}

        <Card className="flex flex-col gap-4">
          <div className="flex flex-wrap items-center justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="srn-invoice">
            <div className="min-w-0">
              <p className="break-words text-[13.5px] font-medium text-ink">
                Invoice <span className="font-mono">{invoice.docNo}</span>
              </p>
              <p className="text-[12.5px] text-ink-3">
                {[customerLabel(invoice.customerName), invoice.docDate ? formatDate(invoice.docDate) : null, invoice.branchName, invoice.grandTotal ? formatMoney(invoice.grandTotal) : null].filter(Boolean).join(" · ")}
              </p>
            </div>
            <Button type="button" variant="outline" size="sm" onClick={() => leave("invoice")}>
              Change invoice
            </Button>
          </div>
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <Field label="Reason" error={errors.reasonCode?.message} required>
              <Controller control={form.control} name="reasonCode" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={reasons.map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder="Choose" />} />
            </Field>
          </div>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="srn-notes" />
          </Field>
        </Card>

        <Card className="flex flex-col gap-4">
          <div>
            <h2 className="text-[13.5px] font-medium text-ink">Step 2. What is coming back</h2>
            <p className="mt-0.5 text-[12.5px] text-ink-3">Leave the quantity blank or 0 for a line that is not returned.</p>
          </div>
          {fields.length === 0 ? (
            <p className="text-[13px] text-ink-3" data-testid="srn-no-lines">
              This invoice has no lines to return.
            </p>
          ) : (
            <ul className="flex flex-col divide-y divide-line border-t border-line" data-testid="srn-lines">
              {fields.map((f, i) => {
                const l = invoiceLines[i];
                const left = l?.returnableQty ?? "0";
                const none = !/[1-9]/.test(left);
                return (
                  <li key={f.id} className="grid items-start gap-3 py-3 lg:grid-cols-[minmax(0,1fr)_8rem_11rem_8rem]" data-testid="srn-line">
                    <div className="min-w-0">
                      <p className="break-words text-[13.5px] font-medium text-ink">{f.itemName}</p>
                      <p className="mt-0.5 text-[12px] text-ink-3">
                        Batch <span className="font-mono">{f.batchNo || "—"}</span>
                        {l?.expiryDate ? ` · expires ${formatDate(l.expiryDate)}` : ""} · Rate {formatMoney(l?.rate ?? "0")}
                        {l?.gstRate && /[1-9]/.test(l.gstRate) ? ` + ${plainNumber(l.gstRate)}% GST` : ""}
                      </p>
                      <p className="mt-0.5 text-[12px] text-ink-3" data-testid="srn-line-figures">
                        Sold {plainNumber(l?.soldQty)} · Already returned {plainNumber(l?.returnedQty)} · <span className="font-medium text-ink-2">Can return {plainNumber(left)}</span>
                      </p>
                    </div>
                    <Field label="Quantity" error={errors.lines?.[i]?.qty?.message} hint={none ? "Nothing left to return" : undefined}>
                      <Input inputMode="decimal" autoComplete="off" disabled={none} className="text-right" {...form.register(`lines.${i}.qty`)} data-testid="srn-qty" />
                    </Field>
                    <Field label="Stock" error={errors.lines?.[i]?.restockState?.message}>
                      <Controller
                        control={form.control}
                        name={`lines.${i}.restockState`}
                        render={({ field }) => (
                          <Select value={field.value} onValueChange={field.onChange} options={restockStates.map((s) => ({ value: s, label: restockChoiceLabel(s) }))} disabled={none} aria-label={`Stock for ${f.itemName}`} />
                        )}
                      />
                    </Field>
                    <div className="flex flex-col gap-1.5 lg:text-right">
                      <span className="text-[12.5px] font-medium text-ink-2">Estimate</span>
                      <span className="font-mono text-[13.5px] tabular-nums text-ink" data-testid="srn-amount">
                        {estimates[i] ? formatMoney(estimates[i]) : "—"}
                      </span>
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
          {linesError && (
            <p role="alert" className="text-[12.5px] text-critical" data-testid="srn-lines-error">
              {linesError}
            </p>
          )}
          <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-1 border-t border-line pt-3">
            <span className="text-[12.5px] text-ink-3">
              {returning} of {fields.length} lines returning (up to {maxLines})
            </span>
            <span className="text-[14px] font-medium text-ink">
              Estimated refund{" "}
              <span className="ml-2 font-mono tabular-nums" data-testid="srn-total">
                {formatMoney(total)}
              </span>
            </span>
          </div>
          <p className="text-[12.5px] text-ink-3" data-testid="srn-estimate-note">
            Estimated refund: quantity x rate plus GST. Final amounts are set when the return is posted.
          </p>
        </Card>
        <p className="text-[12.5px] text-ink-3" data-testid="srn-draft-note">
          This saves a draft. Stock and the credit note are not touched until the return is posted. A saved draft can&rsquo;t be edited; cancel it and write it again. A return without the original bill and exchange are not available.
        </p>
      </FormPage>
      <ConfirmDialog
        open={leaving !== null}
        onOpenChange={(open) => !open && setLeaving(null)}
        title="Leave without saving?"
        description="The return you started is not saved. It will be lost."
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => (leaving === "invoice" ? onChangeInvoice() : router.push(SALES_RETURNS_HREF))}
      />
    </>
  );
}
