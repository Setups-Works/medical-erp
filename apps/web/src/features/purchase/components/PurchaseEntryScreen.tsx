"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Controller, useController, useFieldArray, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { GoodsReceiptDetail } from "@marunthagam/api-client";
import { useKeyText, Button, Callout, Card, ConfirmDialog, DatePicker, Field, Input, Kbd, PageHeader, Select, Skeleton, Textarea, formatDate, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { purchaseEntryForm, type PurchaseEntryForm } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { usePartyOptions, useSupplier, useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreatePurchaseInvoice, useLineItems, useMedicineSearch } from "../entryQueries";
import { addDays, checkBillTotal, estimateEntry } from "../entryTotals";
import { useGoodsReceipt } from "../grnQueries";
import { canInvoiceGrn, grnErrorMessage, invoiceLinesFromGrn } from "../grnUtils";
import { useOrderOptions, useRateLookup } from "../queries";
import { EntryLinesGrid } from "./EntryLinesGrid";
import { EntryTotals } from "./EntryTotals";
import { usePartyTerms } from "@/features/party/groupQueries";
import { PurchaseInvoiceView } from "./PurchaseInvoiceView";
import { PurchaseLineRow } from "./PurchaseLineRow";
import { RateContractsPanel } from "./RateContractsPanel";
import { SearchPicker } from "./SearchPicker";

const blank = (s: string) => (s.trim() === "" ? undefined : s.trim());
const today = () => isoDateInZone("Asia/Kolkata");
const EMPTY = { batchNo: "", expiry: "", qty: "", freeQty: "", rate: "", mrp: "", ptr: "", pts: "", sellingRate: "", schemePct: "", discountPct: "", cashDiscountPct: "", specialDiscountPct: "" };

const INVOICES_HREF = "/purchase/invoices/";

/** A figure the person can't type here: from the supplier master, or set by the server. */
function ReadOnly({ label, value, hint }: { label: string; value: React.ReactNode; hint?: string }) {
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <span className="text-[12.5px] font-medium text-ink-2">{label}</span>
      <span className="flex min-h-9 items-center rounded-ctl bg-side px-3 text-[13.5px] text-ink">{value}</span>
      {hint && <span className="text-[12.5px] text-ink-3">{hint}</span>}
    </div>
  );
}

/** `note`: the goods received note the bill is for; its supplier, branch, batches and good quantities are filled in. */
function EntryForm({ note }: { note?: GoodsReceiptDetail }) {
  const keyText = useKeyText();
  const router = useRouter();
  const options = useOrderOptions();
  const create = useCreatePurchaseInvoice();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [received] = useState(() => (note ? invoiceLinesFromGrn(note, today()) : { lines: [], leftOut: [] }));
  const form = useForm<PurchaseEntryForm>({ resolver: zodResolver(purchaseEntryForm), defaultValues: { supplierId: note?.supplier?.id ?? "", branchId: note?.branchId ?? "", supplierInvoiceNo: "", supplierInvoiceDate: today(), notes: note ? `Goods received note ${note.docNo}` : "", freight: "", otherCharges: "", lines: received.lines } });
  const { ref: supplierRef } = useController({ control: form.control, name: "supplierId" }).field;
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting, isDirty } = form.formState;
  const wide = useMediaQuery("(min-width: 768px)");
  const [leaving, setLeaving] = useState(false);
  const [billTotal, setBillTotal] = useState("");

  const [supplierName, setSupplierName] = useState<string | null>(note?.supplier?.name ?? null);
  const [supplierText, setSupplierText] = useState("");
  const supplierQ = searchTerm(useDebouncedValue(supplierText));
  const supplierHits = useSuppliers({ q: supplierQ, active: true }, 0);
  const rates = useRateLookup(form.watch("supplierId"));
  const terms = usePartyTerms(form.watch("supplierId")).data;
  const agreed = useMemo(() => new Map((rates.data?.items ?? []).filter((r) => r.itemId && r.agreedRate).map((r) => [r.itemId as string, r.agreedRate as string])), [rates.data]);

  const [medicineText, setMedicineText] = useState("");
  const medicineQ = searchTerm(useDebouncedValue(medicineText));
  const medicines = useMedicineSearch(medicineQ);
  const medicineInput = useRef<HTMLInputElement | null>(null);
  const supplierInput = useRef<HTMLInputElement | null>(null);
  const branches = options.data?.branches ?? [];
  const maxLines = options.data?.maxLines;
  // While the search catches up with the typing, the last answer is for other text: Enter must never pick from it.
  const medicineHits = medicineQ && searchTerm(medicineText) === medicineQ && !medicines.isPlaceholderData ? medicines.data?.items : undefined;
  const supplierList = searchTerm(supplierText) === supplierQ && !supplierHits.isPlaceholderData ? supplierHits.data?.items : undefined;

  const supplier = useSupplier(form.watch("supplierId")).data;
  const party = usePartyOptions().data;
  const invoiceDate = form.watch("supplierInvoiceDate");
  // The same rule as the server: a supplier who may not collect GST (composition, unregistered) bills none.
  const registration = party?.registrationTypes?.find((t) => t.code === supplier?.profile?.registrationType);
  const chargesTax = registration ? registration.inputCredit !== false : Boolean(supplier?.gstin);
  const drugLicence = supplier?.profile?.licences?.filter((l) => l.kind === "DRUG" && l.validTo).sort((a, b) => (b.validTo ?? "").localeCompare(a.validTo ?? ""))[0]?.validTo;
  const watched = form.watch("lines");
  const { items, gstOf } = useLineItems(watched.map((l) => l.itemId));
  const gstRates = watched.map((l) => (supplier && !chargesTax ? "0" : gstOf(l.itemId)));
  const estimate = estimateEntry(watched, gstRates, [form.watch("freight"), form.watch("otherCharges")]);
  const problems = Object.keys(errors).filter((k) => k !== "lines").length + (Array.isArray(errors.lines) ? errors.lines.reduce((n, l) => n + Object.keys(l ?? {}).length, 0) : errors.lines ? 1 : 0);

  // The search box stands in for supplierId, so a missing supplier gets the focus when the form is checked.
  useEffect(() => {
    const onBox = (act: (el: HTMLInputElement) => void) => () => supplierInput.current && act(supplierInput.current);
    supplierRef({ focus: onBox((el) => el.focus()), select: onBox((el) => el.select()), setCustomValidity: () => undefined, reportValidity: () => undefined });
  }, [supplierRef]);
  // The supplier comes first; from a goods received note it is already known.
  const pickSupplierFirst = !note;
  useEffect(() => {
    if (pickSupplierFirst) supplierInput.current?.focus();
  }, [pickSupplierFirst]);

  const addLine = (id: string) => {
    const item = medicineHits?.find((i) => i.id === id);
    if (!item || (maxLines && lines.fields.length >= maxLines)) return;
    // The supplier's usual discounts (PTY-27) start on each new line; the bill in hand can change them.
    const usual = (v?: string) => (v && /[1-9]/.test(v) ? v : "");
    lines.append({ ...EMPTY, discountPct: usual(terms?.discountPct), cashDiscountPct: usual(terms?.cashDiscountPct), specialDiscountPct: usual(terms?.specialDiscountPct), itemId: id, itemName: item.name ?? "" }, { focusName: `lines.${lines.fields.length}.batchNo` });
    setMedicineText("");
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    // A bill total that was typed must agree with the lines; leaving it empty skips the check.
    const check = checkBillTotal(billTotal, estimate.total);
    if (check.state === "invalid") return setFormError("Enter the supplier's bill total in rupees, up to 2 decimals, or leave it empty.");
    if (check.state === "differs" && estimate.complete) return setFormError(`The lines differ from the supplier's bill total by ${formatMoney(check.by)}. Correct the lines, or clear the bill total to save anyway.`);
    try {
      const saved = await create.mutateAsync({
        idempotencyKey: key.get(),
        body: {
          supplierId: v.supplierId,
          branchId: v.branchId || undefined,
          supplierInvoiceNo: v.supplierInvoiceNo,
          supplierInvoiceDate: v.supplierInvoiceDate,
          notes: blank(v.notes),
          freight: blank(v.freight),
          otherCharges: blank(v.otherCharges),
          lines: v.lines.map((l) => ({
            itemId: l.itemId, batchNo: l.batchNo, expiry: l.expiry, qty: l.qty, freeQty: blank(l.freeQty), rate: l.rate, mrp: l.mrp,
            ptr: blank(l.ptr), pts: blank(l.pts), sellingRate: blank(l.sellingRate), schemePct: blank(l.schemePct), discountPct: blank(l.discountPct),
            cashDiscountPct: blank(l.cashDiscountPct), specialDiscountPct: blank(l.specialDiscountPct),
          })),
        },
      });
      key.reset();
      router.replace(`/purchase/invoices/new/?id=${saved.id}`);
    } catch (e) {
      key.reset();
      setFormError(problemMessage(e, "Couldn't save the invoice."));
    }
  });
  const removeLine = (i: number) => {
    lines.remove(i);
    medicineInput.current?.focus();
  };
  const cancel = () => (isDirty ? setLeaving(true) : router.push(INVOICES_HREF));

  // NAV-05: the transaction keys of KEYBOARD_SHORTCUTS.md. F10 saves the draft here; posting is the next step on the saved invoice.
  const changeSupplier = () => { setSupplierName(null); form.setValue("supplierId", ""); setTimeout(() => supplierInput.current?.focus(), 0); };
  useGridShortcuts({
    item: () => medicineInput.current?.focus(),
    party: () => (supplierName ? changeSupplier() : supplierInput.current?.focus()),
    batch: () => { const last = lines.fields.length - 1; if (last >= 0) form.setFocus(`lines.${last}.batchNo`); },
    save: () => void onSubmit(),
    newLine: () => medicineInput.current?.focus(),
  });
  // Ctrl+Delete removes the line the cursor is in (the same key as the order grids).
  const onLinesKey = (e: React.KeyboardEvent<HTMLUListElement>) => {
    if (!e.ctrlKey || e.key !== "Delete") return;
    const row = (e.target as HTMLElement).closest("li");
    const at = row ? Array.from(e.currentTarget.children).indexOf(row) : -1;
    if (at < 0) return;
    e.preventDefault();
    removeLine(at);
  };

  return (
    <form onSubmit={onSubmit} noValidate data-full-bleed className="flex min-h-0 flex-1 flex-col gap-4 px-4 pt-6 sm:px-6 lg:overflow-y-auto" data-testid="purchase-entry" onKeyDown={(e) => { if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") { e.preventDefault(); void onSubmit(); } }}>
      <PageHeader
        eyebrow="Purchase · supplier bills"
        title="Create purchase invoice"
        className="mb-0"
        actions={<Button variant="outline" onClick={cancel} data-testid="purchase-cancel">Cancel</Button>}
      />
      {note && (
        <Callout tone="info">
          <span data-testid="purchase-from-grn">
            {`Filled from goods received note ${note.docNo}${note.challanNo ? ` (challan ${note.challanNo})` : ""}: received less damaged. Enter the supplier's invoice number and each rate, save, then post it into stock.`}
          </span>
        </Callout>
      )}
      {received.leftOut.length > 0 && (
        <Callout tone="warning"><span data-testid="purchase-grn-left-out">{`Left out because the batch has expired or everything was damaged: ${received.leftOut.join(", ")}.`}</span></Callout>
      )}
      {formError && <Callout tone="critical"><span data-testid="purchase-error">{formError}</span></Callout>}
      {drugLicence && invoiceDate && drugLicence < invoiceDate && (
        <Callout tone="critical"><span data-testid="supplier-licence-expired">{`${supplierName}'s drug licence expired on ${formatDate(drugLicence)}. Check it with the supplier before you post this bill.`}</span></Callout>
      )}
      {supplier?.profile?.rateMode === "INCLUSIVE" && (
        <Callout tone="warning">This supplier usually bills rates including GST. Enter each rate before GST.</Callout>
      )}
      <Card className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <div className="sm:col-span-2">
          {supplierName ? (
            <div className="flex flex-col gap-1.5">
              <span className="text-[12.5px] font-medium text-ink-2">Supplier</span>
              <div className="flex min-h-9 items-center justify-between gap-2 rounded-ctl pr-1 pl-3 shadow-[inset_0_0_0_1px_var(--line-2)]">
                <span className="min-w-0 truncate text-[14px] font-medium text-ink" data-testid="purchase-supplier">{supplierName}</span>
                <Button variant="ghost" size="sm" onClick={changeSupplier}>Change <Kbd>F3</Kbd></Button>
              </div>
              <span className="text-[12.5px] text-ink-3">
                {[supplier?.gstin ? `GSTIN ${supplier.gstin}` : supplier && "No GSTIN", drugLicence && `Drug licence valid till ${formatDate(drugLicence)}`, supplier?.phone].filter(Boolean).join(" · ")}
              </span>
            </div>
          ) : (
            <SearchPicker
              label="Supplier"
              placeholder="Search by name, code, GSTIN or phone"
              testId="purchase-supplier-picker"
              text={supplierText}
              onTextChange={setSupplierText}
              hits={supplierList?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: s.gstin }))}
              searching={supplierHits.isFetching}
              active
              error={supplierHits.isError ? problemMessage(supplierHits.error, "Couldn't search the suppliers.") : null}
              emptyText="No active supplier matches."
              fieldError={errors.supplierId?.message}
              inputRef={supplierInput}
              floating
              required
              onPick={(id) => {
                setSupplierName(supplierList?.find((s) => s.id === id)?.name ?? "");
                form.setValue("supplierId", id, { shouldValidate: true, shouldDirty: true });
                form.setFocus("supplierInvoiceNo");
              }}
            />
          )}
        </div>
        <ReadOnly label="Purchase number" value="Assigned on save" />
        {branches.length > 1 ? (
          <Field label="Receive into (branch)" required error={errors.branchId?.message}>
            <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />} />
          </Field>
        ) : (
          <ReadOnly label="Receive into (branch)" value={note?.branchName ?? branches[0]?.name ?? "—"} />
        )}
        <Field label="Supplier invoice number" required error={errors.supplierInvoiceNo?.message}>
          <Input maxLength={40} autoComplete="off" placeholder="As printed on the bill" className="font-mono" data-testid="purchase-number" {...form.register("supplierInvoiceNo")} />
        </Field>
        <Field label="Supplier invoice date" required error={errors.supplierInvoiceDate?.message}>
          <Controller control={form.control} name="supplierInvoiceDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={today()} />} />
        </Field>
        <ReadOnly label="Credit days" value={supplier?.creditDays == null ? "—" : supplier.creditDays} hint="From the supplier master" />
        <ReadOnly label="Due date" value={supplier?.creditDays == null || !invoiceDate ? "—" : formatDate(addDays(invoiceDate, supplier.creditDays))} hint="Bill date + credit days" />
      </Card>
      <section aria-label="Lines" className="rounded-card border border-line bg-raised">
        <div className="flex flex-wrap items-end gap-3 px-4 py-3.5">
          <div className="min-w-0 max-w-xl flex-1 basis-64">
        <SearchPicker
          label="Add a medicine"
          hint="Search by name, salt, code or barcode, then press Enter."
          placeholder="Search a medicine"
          testId="purchase-medicine-picker"
          text={medicineText}
          onTextChange={setMedicineText}
          hits={medicineHits?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: i.manufacturerName }))}
          searching={medicines.isFetching}
          active={Boolean(medicineQ)}
          error={medicines.isError ? problemMessage(medicines.error, "Couldn't search the medicines.") : null}
          emptyText="No active medicine matches."
          onPick={addLine}
          inputRef={medicineInput}
          floating
        />
          </div>
          <span className="pb-2 text-[12.5px] text-ink-3" data-testid="purchase-line-count">{`${lines.fields.length}${maxLines ? ` of ${maxLines}` : ""} ${lines.fields.length === 1 && !maxLines ? "line" : "lines"}`}</span>
        </div>
        {lines.fields.length === 0 ? (
          <div className="border-t border-line px-4 py-10 text-center text-[13.5px] text-ink-3">
            <p className="font-medium text-ink">No items yet</p>
            <p>Search above or scan a barcode to add the first medicine.</p>
          </div>
        ) : wide ? (
          <EntryLinesGrid form={form} rows={lines.fields} estimates={estimate.lines} gstRates={gstRates} items={items} agreed={agreed} onRemove={removeLine} onDone={() => medicineInput.current?.focus()} />
        ) : (
          <ul onKeyDown={onLinesKey} className="flex flex-col divide-y divide-line border-t border-line">
            {lines.fields.map((l, i) => (
              <PurchaseLineRow key={l.id} form={form} index={i} agreed={agreed.get(l.itemId)} onRemove={() => removeLine(i)} />
            ))}
          </ul>
        )}
        {errors.lines?.message && <p role="alert" className="border-t border-line px-4 py-2.5 text-[12.5px] text-critical">{errors.lines.message}</p>}
      </section>
      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_400px]">
        <Card>
          <h2 className="mb-3 text-[14px] font-medium text-ink">Charges, bill total and notes</h2>
          <div className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2">
            <Field label="Freight" optional hint="Billed without GST; shared over the lines into each batch's cost." error={errors.freight?.message}>
              <Input inputMode="decimal" maxLength={12} autoComplete="off" placeholder="0.00" className="text-right font-mono" data-testid="purchase-freight" {...form.register("freight")} />
            </Field>
            <Field label="Other charges" optional hint="Packing, loading and the like." error={errors.otherCharges?.message}>
              <Input inputMode="decimal" maxLength={12} autoComplete="off" placeholder="0.00" className="text-right font-mono" data-testid="purchase-other-charges" {...form.register("otherCharges")} />
            </Field>
            <Field label="Supplier bill total" optional hint="If entered, it must match the lines. It isn't saved.">
              <Input inputMode="decimal" maxLength={15} autoComplete="off" placeholder="As printed" className="text-right font-mono" value={billTotal} onChange={(e) => setBillTotal(e.target.value)} data-testid="purchase-bill-total" />
            </Field>
            <ReadOnly label="Supplier bill scan or PDF" value="Attach it after saving" />
            <Field label="Notes" optional error={errors.notes?.message} className="sm:col-span-2">
              <Textarea rows={2} {...form.register("notes")} />
            </Field>
          </div>
        </Card>
        <EntryTotals estimate={estimate} lineCount={lines.fields.length} billTotal={billTotal} />
      </div>
      {form.watch("supplierId") && <RateContractsPanel supplierId={form.watch("supplierId")} />}
      <div className="sticky bottom-0 z-10 -mx-4 mt-auto flex flex-wrap items-center gap-3 border-t border-line bg-paper px-4 py-3 sm:-mx-6 sm:px-6">
        <span role="status" className={problems ? "text-[13px] text-critical" : "text-[13px] text-ink-3"}>
          {problems ? `${problems} ${problems === 1 ? "thing" : "things"} to fix` : isDirty ? "Unsaved changes" : "No changes yet"}
        </span>
        <span className="ml-auto hidden text-[12.5px] text-ink-3 lg:block">{keyText("F2 medicine · F3 supplier · F5 batch · Enter next cell · Ctrl+Delete remove line")}</span>
        <Button type="submit" className="ml-auto lg:ml-0" loading={isSubmitting} data-testid="purchase-save">
          Save draft <span aria-hidden className="font-mono text-[11px] opacity-70">F10</span>
        </Button>
      </div>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description="What you typed on this bill will be lost."
        confirmLabel="Discard"
        cancelLabel="Keep editing"
        tone="destructive"
        onConfirm={() => router.push(INVOICES_HREF)}
      />
    </form>
  );
}

/** Loads the note first, so the form starts with its values. */
function EntryFromNote({ id }: { id: string }) {
  const note = useGoodsReceipt(id);
  if (note.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void note.refetch()}>Try again</Button>}>
        {grnErrorMessage(note.error, "Couldn't open this goods received note.")}
      </Callout>
    );
  }
  if (!note.data) return <Skeleton className="h-64" />;
  if (!canInvoiceGrn(note.data.status)) return <Callout tone="warning">{`Goods received note ${note.data.docNo} is cancelled, so an invoice can't be created from it.`}</Callout>;
  return <EntryForm key={note.data.id} note={note.data} />;
}

/** /purchase/invoices/new: enter a supplier's bill, blank or from a goods received note (`?grn=`); with `?id=` the saved invoice, to post or reverse. */
export function PurchaseEntryScreen() {
  const params = useSearchParams();
  const id = params.get("id") ?? "";
  const grn = params.get("grn") ?? "";
  const permissions = usePermissions();
  if (!permissions.isPending && !permissions.isError && !permissions.has(id ? "purchase.invoice.view" : "purchase.invoice.create")) {
    return <Callout tone="warning">You don&rsquo;t have permission to {id ? "see" : "enter"} purchase invoices. Ask the business owner if you need it.</Callout>;
  }
  if (id) return <PurchaseInvoiceView id={id} />;
  return grn ? <EntryFromNote id={grn} /> : <EntryForm />;
}
