"use client";

import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import { Callout, Card, ConfirmDialog, DatePicker, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { newQuotationFormFor, type QuotationLineForm } from "@marunthagam/validation";
import { DocumentForm } from "@/components/DocumentForm";
import { DocumentLines } from "@/components/DocumentLines";
import { DocumentTotals } from "@/components/DocumentTotals";
import { LinesTable } from "@/components/LinesTable";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { indiaToday } from "@/features/platform/utils";
import { PosCustomerPicker } from "@/features/pos/components/PosCustomerPicker";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCreateQuotation, useQuotationOptions } from "../queries";

const LIST_HREF = "/sales/quotations/";

type Row = QuotationLineForm & { id: string; name: string };

/**
 * New quotation (/sales/quotations/new, POS-19): branch, an optional customer, the medicines with quantity and discount, a
 * valid-until date and notes. The prices come back from the counter's engine, so no total is shown before it is made.
 */
export function NewQuotationScreen() {
  const router = useRouter();
  const eyebrow = useDocEyebrow("Sales · Quotations");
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
      router.push(`${LIST_HREF}?id=${encodeURIComponent(d.id ?? "")}`);
    } catch (e) {
      setFormError(problemMessage(e, "Couldn’t make the quotation.") ?? applyApiError(e, () => undefined, {}));
    } finally {
      setSubmitting(false);
    }
  });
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
  useGridShortcuts({ item: () => medicineInput.current?.focus(), save: () => void submit(), newLine: () => medicineInput.current?.focus() }, !leaving && !submitting);

  if (options.data && !options.data.canManage) {
    return <Callout tone="warning">You don&rsquo;t have permission to make quotations. Ask the business owner if you need it.</Callout>;
  }

  return (
    <>
      <DocumentForm
        eyebrow={eyebrow}
        title="New quotation"
        error={formError}
        onSubmit={(e) => void submit(e)}
        onCancel={leave}
        submitLabel="Make the quotation"
        submitTestId="quote-submit"
        saving={submitting}
        dirty={dirty}
        problems={Object.keys(errors).length}
        keys="F2 medicine · Enter next cell · Ctrl+Delete remove line"
        data-testid="quote-form"
      >
        <Card className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4">
          <div className="sm:col-span-2"><PosCustomerPicker onPick={setCustomer} /></div>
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
          <Field label="Bill discount %" optional error={errors.billDiscountPct}>
            <Input inputMode="decimal" autoComplete="off" className="text-right font-mono" {...form.register("billDiscountPct")} />
          </Field>
        </Card>

        <DocumentLines
          search={
            <SearchPicker
              label="Add a medicine"
              hint="Search by name, salt or code, then press Enter."
              placeholder="Search a medicine"
              testId="quote-item"
              text={medicineText}
              onTextChange={setMedicineText}
              hits={hits?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: [i.manufacturerName, packText(i)].filter(Boolean).join(" · ") || undefined }))}
              searching={medicines.isFetching}
              active={Boolean(medicineQ)}
              error={medicines.isError ? problemMessage(medicines.error, "Couldn't search the medicines.") : null}
              emptyText="No active medicine matches."
              onPick={add}
              inputRef={medicineInput}
              floating
            />
          }
          count={`${rows.length} ${rows.length === 1 ? "line" : "lines"}`}
          note="A quotation holds no stock and is not a tax document."
          empty={rows.length === 0 ? { title: "No items yet", text: "Search above to add the first medicine." } : undefined}
          error={errors.lines}
        >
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
            ]}
          />
        </DocumentLines>

        <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_400px]">
          <Card>
            <Field label="Notes" optional error={errors.notes}>
              <Textarea rows={2} maxLength={300} {...form.register("notes")} />
            </Field>
          </Card>
          <DocumentTotals label="Lines" value={String(rows.length)} note="The prices, GST and total are worked out when the quotation is made." />
        </div>
      </DocumentForm>
      <ConfirmDialog open={leaving} onOpenChange={setLeaving} title="Leave without saving?" description="What you typed on this quotation will be lost." confirmLabel="Discard" cancelLabel="Keep editing" tone="destructive" onConfirm={() => router.push(LIST_HREF)} />
    </>
  );
}
