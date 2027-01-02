"use client";

import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import { d, fixed } from "@marunthagam/billing-engine";
import { Callout, ConfirmDialog, DatePicker, Field, Input, Select, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { newQuotationFormFor, type QuotationLineForm } from "@marunthagam/validation";
import { BillingFrame } from "@/components/BillingFrame";
import { BillingSetupDialog } from "@/components/BillingSetupDialog";
import { FieldRow } from "@/components/FieldRow";
import { LinesTable } from "@/components/LinesTable";
import { PartyPanel } from "@/components/PartyPanel";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { indiaToday } from "@/features/platform/utils";
import { PosCustomerPicker } from "@/features/pos/components/PosCustomerPicker";
import { PosPanel } from "@/features/pos/components/PosPanel";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError, problemMessage } from "@/lib/problem";
import { quotationQuoteBody, useCreateQuotation, useQuotationOptions, useQuotationQuote } from "../queries";

/** The fields asked for in the dialog, not on the billing screen. */
const HEAD_FIELDS = ["branchId", "customerName", "validUntil"];
const LIST_HREF = "/sales/quotations/";

type Row = QuotationLineForm & { id: string; name: string };

/**
 * New quotation (/sales/quotations/new, POS-19), typed like a counter bill: a dialog asks for the customer (optional), branch and
 * valid-until date, then medicines are added with quantity and discount while the side shows the price, GST and total the
 * counter would bill now.
 */
export function NewQuotationScreen() {
  const router = useRouter();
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

  const [leaving, setLeaving] = useState(false);
  const [started, setStarted] = useState(false);
  const [choosing, setChoosing] = useState(true);
  // What it comes to, from the counter's own engine: asked again shortly after the typing stops.
  const asked = useDebouncedValue(JSON.stringify(quotationQuoteBody(form.watch("branchId"), customer?.id, form.watch("billDiscountPct"), rows)));
  const quoted = useQuotationQuote(JSON.parse(asked) as ReturnType<typeof quotationQuoteBody>);
  const quote = rows.length > 0 ? quoted.data : undefined;
  const t = quote?.totals;
  // One priced line per line asked for, in the same order; while they differ the new answer is on its way.
  const priced = quote?.lines?.length === rows.length ? quote.lines : [];
  const [medicineText, setMedicineText] = useState("");
  const medicineQ = searchTerm(useDebouncedValue(medicineText));
  const medicines = useItemPick(medicineQ);
  // While the search catches up with the typing, the last answer is for other text: Enter must never pick from it.
  const hits = medicineQ && searchTerm(medicineText) === medicineQ && !medicines.isPlaceholderData ? medicines.data?.items : undefined;
  const medicineInput = useRef<HTMLInputElement | null>(null);

  const submit = form.handleSubmit(async (v) => {
    setFormError(null);
    const check = schema.safeParse({ ...v, lines: rows.map(({ itemId, qty, discountPct }) => ({ itemId, qty, discountPct })) });
    if (!check.success) {
      const found = Object.fromEntries(check.error.issues.map((i) => [i.path.join("."), i.message]));
      setErrors(found);
      if (HEAD_FIELDS.some((f) => f in found)) setChoosing(true);
      return;
    }
    setErrors({});
    setSubmitting(true);
    try {
      const made = await create.mutateAsync({
        body: { branchId: v.branchId, partyId: customer?.id, customerName: customer ? undefined : v.customerName.trim() || undefined, notes: v.notes.trim() || undefined, validUntil: v.validUntil || undefined, billDiscountPct: v.billDiscountPct.trim() || undefined, lines: rows.map((r) => ({ itemId: r.itemId, qty: r.qty.trim(), discountPct: r.discountPct?.trim() || undefined })) },
        key: key.get(),
      });
      key.reset();
      toast.success(`Quotation ${made.docNo} made.`);
      router.push(`${LIST_HREF}?id=${encodeURIComponent(made.id ?? "")}`);
    } catch (e) {
      setFormError(problemMessage(e, "Couldn’t make the quotation.") ?? applyApiError(e, () => undefined, {}));
    } finally {
      setSubmitting(false);
    }
  });
  const toSearch = () => setTimeout(() => medicineInput.current?.focus(), 0);
  const start = () => {
    // Only what the dialog asks for is checked here; the lines come next.
    const check = schema.safeParse({ ...form.getValues(), lines: [] });
    const found = check.success ? {} : Object.fromEntries(check.error.issues.filter((i) => HEAD_FIELDS.includes(String(i.path[0]))).map((i) => [i.path.join("."), i.message]));
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setStarted(true);
    setChoosing(false);
    toSearch();
  };
  const setRow = (i: number, patch: Partial<Row>) => setRows((rs) => rs.map((r, n) => (n === i ? { ...r, ...patch } : r)));
  const add = (id: string) => {
    const item = hits?.find((i) => i.id === id);
    if (!item) return;
    setRows((rs) => [...rs, { id: crypto.randomUUID(), itemId: id, name: item.name ?? "", qty: "1", discountPct: "" }]);
    setMedicineText("");
  };
  const remove = (i: number) => {
    setRows((rs) => rs.filter((_, n) => n !== i));
    medicineInput.current?.focus();
  };
  const dirty = rows.length > 0 || customer !== null || form.formState.isDirty;
  const leave = () => (dirty ? setLeaving(true) : router.push(LIST_HREF));
  useGridShortcuts({ item: () => medicineInput.current?.focus(), party: () => setChoosing(true), save: () => void submit(), newLine: () => medicineInput.current?.focus() }, !choosing && !leaving && !submitting);

  if (options.data && !options.data.canManage) {
    return <Callout tone="warning">You don&rsquo;t have permission to make quotations. Ask the business owner if you need it.</Callout>;
  }

  return (
    <>
      <BillingFrame
        title="New quotation"
        dirty={dirty}
        party={customer?.name ?? form.watch("customerName").trim()}
        meta="Holds no stock and is not a tax document"
        onSubmit={() => void submit()}
        onCancel={leave}
        error={formError ?? errors.lines ?? (quoted.isError && !quoted.isFetching ? problemMessage(quoted.error, "Couldn’t work out the prices. Check your connection.") : null)}
        errorTestId="quote-error"
        search={
          <SearchPicker
              label="Add a medicine"
              placeholder="Search by name, salt or code, then press Enter"
              testId="quote-item"
              text={medicineText}
              onTextChange={setMedicineText}
              hits={hits?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: [i.manufacturerName, packText(i)].filter(Boolean).join(" · ") || undefined }))}
              searching={medicines.isFetching}
              active={Boolean(medicineQ)}
              error={medicines.isError ? problemMessage(medicines.error, "Couldn't search the medicines.") : null}
              emptyText="No active medicine matches." emptyAdd="medicine"
              onPick={add}
              inputRef={medicineInput}
              floating
            />
        }
        keys="F2 medicine · F3 customer · Enter next cell · Ctrl+Delete remove line"
        side={
          <>
            <PartyPanel title="Customer" name={customer?.name || form.watch("customerName") || "Walk-in customer"} nameTestId="quote-party-name" onChange={() => setChoosing(true)} changeTestId="quote-change-party">
              <p>{form.watch("validUntil") ? `Valid until ${formatDate(form.watch("validUntil"))}` : options.data ? `Valid for ${options.data.defaultValidityDays} days` : ""}</p>
            </PartyPanel>
            <PosPanel title="Discount and notes">
              <Field label="Bill discount %" optional error={errors.billDiscountPct}>
            <Input inputMode="decimal" autoComplete="off" className="text-right font-mono" {...form.register("billDiscountPct")} />
          </Field>
              <Field label="Notes" optional error={errors.notes}>
              <Textarea rows={2} maxLength={300} {...form.register("notes")} />
            </Field>
            </PosPanel>
          </>
        }
        totals={[
          { label: `Gross · ${rows.length} ${rows.length === 1 ? "line" : "lines"}`, value: formatMoney(t?.subTotal ?? "0") },
          { label: "Discounts", value: formatMoney(fixed(d(t?.itemDiscount ?? "0").plus(t?.billDiscount ?? "0"), 2)) },
          { label: "Taxable value", value: formatMoney(t?.taxable ?? "0") },
          { label: "GST", value: formatMoney(fixed([t?.cgst, t?.sgst, t?.igst, t?.cess].reduce((sum, x) => sum.plus(x ?? "0"), d(0)), 2)) },
          { label: "Round off", value: formatMoney(t?.roundOff ?? "0") },
        ]}
        totalLabel="Quotation total"
        total={formatMoney(t?.grandTotal ?? "0")}
        totalTestId="quote-total"
        note="At today’s prices. Converting it later bills at that day’s price and GST."
        problems={Object.keys(errors).length}
        submitLabel="Save quotation"
        submitTestId="quote-submit"
        saving={submitting}
        data-testid="quote-form"
      >
        {rows.length > 0 && (
          <LinesTable
            label="Quotation lines"
            data-testid="quote-rows"
            rows={rows}
            getKey={(r) => r.id}
            onRemove={remove}
            removeLabel={(r) => `Remove ${r.name}`}
            onDone={() => medicineInput.current?.focus()}
            columns={[
              {
                key: "item",
                header: "Item",
                cell: (r, i) => (
                  <>
                    <span className="block">{r.name}</span>
                    {(errors[`lines.${i}.qty`] || errors[`lines.${i}.discountPct`]) && <span role="alert" className="block text-[12px] font-normal text-critical">{errors[`lines.${i}.qty`] ?? errors[`lines.${i}.discountPct`]}</span>}
                  </>
                ),
              },
              { key: "qty", header: "Qty", numeric: true, cell: (r, i) => <Input inputMode="decimal" autoComplete="off" autoFocus className="w-24" aria-label={`Quantity of ${r.name}`} value={r.qty} onFocus={(e) => e.target.select()} onChange={(e) => setRow(i, { qty: e.target.value })} data-testid="quote-qty" /> },
              { key: "disc", header: "Disc %", numeric: true, cell: (r, i) => <Input inputMode="decimal" autoComplete="off" className="w-20" aria-label={`Discount percent of ${r.name}`} value={r.discountPct ?? ""} onChange={(e) => setRow(i, { discountPct: e.target.value })} /> },
              { key: "mrp", header: "MRP", numeric: true, cell: (_, i) => (priced[i]?.mrp ? formatMoney(priced[i]?.mrp) : "—") },
              { key: "gst", header: "GST", numeric: true, cell: (_, i) => <span className="text-ink-3">{priced[i]?.gstRate ? `${priced[i]?.gstRate}%` : "—"}</span> },
              { key: "amount", header: "Amount", numeric: true, cell: (_, i) => <span className="font-medium" data-testid="quote-amount">{priced[i]?.total ? formatMoney(priced[i]?.total) : "—"}</span> },
            ]}
          />
        )}
      </BillingFrame>
      <BillingSetupDialog
        open={choosing}
        started={started}
        title="New quotation"
        changeTitle="Customer and validity"
        description="Choose the customer, or leave it empty for a walk-in, then add the medicines."
        startLabel="Create quotation"
        onStart={start}
        onClose={() => {
          if (!started) return router.push(LIST_HREF);
          setChoosing(false);
          toSearch();
        }}
        data-testid="quote-setup"
        startTestId="quote-start"
      >
        <PosCustomerPicker initial={customer} onPick={setCustomer} />
        <FieldRow className="sm:grid-cols-2">
          {!customer && (
            <Field label="Customer name" hint="When the customer isn't on the list." optional error={errors.customerName}>
              <Input maxLength={200} autoComplete="off" {...form.register("customerName")} data-testid="quote-customer" />
            </Field>
          )}
          <Field label="Branch" error={errors.branchId} required>
            <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" data-testid="quote-branch" />} />
          </Field>
          <Field label="Valid until" optional hint={options.data ? `Leave empty for ${options.data.defaultValidityDays} days.` : undefined} error={errors.validUntil}>
            <Controller control={form.control} name="validUntil" render={({ field }) => <DatePicker value={field.value ?? ""} onChange={field.onChange} min={today} />} />
          </Field>
        </FieldRow>
      </BillingSetupDialog>
      <ConfirmDialog open={leaving} onOpenChange={setLeaving} title="Leave without saving?" description="What you typed on this quotation will be lost." confirmLabel="Discard" cancelLabel="Keep editing" tone="destructive" onConfirm={() => router.push(LIST_HREF)} />
    </>
  );
}
