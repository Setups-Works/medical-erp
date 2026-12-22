"use client";

import { useMemo, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { GoodsReceiptDetail } from "@meno/api-client";
import { Button, Callout, Card, DatePicker, Field, Input, PageHeader, Select, Skeleton, Textarea, isoDateInZone } from "@meno/ui";
import { purchaseEntryForm, type PurchaseEntryForm } from "@meno/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreatePurchaseInvoice, useMedicineSearch } from "../entryQueries";
import { useGoodsReceipt } from "../grnQueries";
import { canInvoiceGrn, grnErrorMessage, invoiceLinesFromGrn } from "../grnUtils";
import { useOrderOptions, useRateLookup } from "../queries";
import { PurchaseInvoiceView } from "./PurchaseInvoiceView";
import { PurchaseLineRow } from "./PurchaseLineRow";
import { RateContractsPanel } from "./RateContractsPanel";
import { SearchPicker } from "./SearchPicker";

const blank = (s: string) => (s.trim() === "" ? undefined : s.trim());
const today = () => isoDateInZone("Asia/Kolkata");
const EMPTY = { batchNo: "", expiry: "", qty: "", freeQty: "", rate: "", mrp: "", ptr: "", pts: "", sellingRate: "", schemePct: "", discountPct: "" };

/** `note`: the goods received note the bill is for; its supplier, branch, batches and good quantities are filled in. */
function EntryForm({ note }: { note?: GoodsReceiptDetail }) {
  const router = useRouter();
  const options = useOrderOptions();
  const create = useCreatePurchaseInvoice();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [received] = useState(() => (note ? invoiceLinesFromGrn(note, today()) : { lines: [], leftOut: [] }));
  const form = useForm<PurchaseEntryForm>({ resolver: zodResolver(purchaseEntryForm), defaultValues: { supplierId: note?.supplier?.id ?? "", branchId: note?.branchId ?? "", supplierInvoiceNo: "", supplierInvoiceDate: today(), notes: note ? `Goods received note ${note.docNo}` : "", freight: "", otherCharges: "", lines: received.lines } });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;

  const [supplierName, setSupplierName] = useState<string | null>(note?.supplier?.name ?? null);
  const [supplierText, setSupplierText] = useState("");
  const supplierHits = useSuppliers({ q: searchTerm(useDebouncedValue(supplierText)), active: true }, 0);
  const rates = useRateLookup(form.watch("supplierId"));
  const agreed = useMemo(() => new Map((rates.data?.items ?? []).filter((r) => r.itemId && r.agreedRate).map((r) => [r.itemId as string, r.agreedRate as string])), [rates.data]);

  const [medicineText, setMedicineText] = useState("");
  const medicineQ = searchTerm(useDebouncedValue(medicineText));
  const medicines = useMedicineSearch(medicineQ);
  const medicineInput = useRef<HTMLInputElement | null>(null);
  const supplierInput = useRef<HTMLInputElement | null>(null);
  const branches = options.data?.branches ?? [];
  const maxLines = options.data?.maxLines;

  const addLine = (id: string) => {
    const item = medicines.data?.items?.find((i) => i.id === id);
    if (!item || (maxLines && lines.fields.length >= maxLines)) return;
    lines.append({ ...EMPTY, itemId: id, itemName: item.name ?? "" }, { focusName: `lines.${lines.fields.length}.batchNo` });
    setMedicineText("");
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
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
    lines.remove(at);
    medicineInput.current?.focus();
  };

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="purchase-entry" onKeyDown={(e) => { if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") { e.preventDefault(); void onSubmit(); } }}>
      <PageHeader eyebrow="Purchase" title="Create purchase invoice" description="Enter the supplier's bill, check the totals, then post it into stock." className="mb-0" />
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
      <Card className="grid gap-4 md:grid-cols-2">
        <div className="md:col-span-2">
          {supplierName ? (
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-[12.5px] text-ink-3">Supplier</span>
              <span className="text-[13.5px] font-medium text-ink" data-testid="purchase-supplier">{supplierName}</span>
              <Button type="button" variant="ghost" size="sm" onClick={changeSupplier}>Change</Button>
            </div>
          ) : (
            <SearchPicker
              label="Supplier"
              placeholder="Search by name, code, GSTIN or phone"
              testId="purchase-supplier-picker"
              text={supplierText}
              onTextChange={setSupplierText}
              hits={supplierHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: s.gstin }))}
              searching={supplierHits.isFetching}
              active
              error={supplierHits.isError ? problemMessage(supplierHits.error, "Couldn't search the suppliers.") : null}
              emptyText="No active supplier matches."
              fieldError={errors.supplierId?.message}
              inputRef={supplierInput}
              onPick={(id) => {
                setSupplierName(supplierHits.data?.items?.find((s) => s.id === id)?.name ?? "");
                form.setValue("supplierId", id, { shouldValidate: true });
              }}
            />
          )}
        </div>
        {branches.length > 1 && (
          <Field label="Branch" error={errors.branchId?.message}>
            <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />} />
          </Field>
        )}
        <Field label="Supplier invoice number" error={errors.supplierInvoiceNo?.message}>
          <Input maxLength={40} autoComplete="off" data-testid="purchase-number" {...form.register("supplierInvoiceNo")} />
        </Field>
        <Field label="Invoice date" error={errors.supplierInvoiceDate?.message}>
          <Controller control={form.control} name="supplierInvoiceDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={today()} />} />
        </Field>
        <Field label="Freight" optional hint="Billed without GST; shared over the lines by value into each batch's cost." error={errors.freight?.message}>
          <Input inputMode="decimal" maxLength={12} autoComplete="off" data-testid="purchase-freight" {...form.register("freight")} />
        </Field>
        <Field label="Other charges" optional hint="Packing, loading and the like." error={errors.otherCharges?.message}>
          <Input inputMode="decimal" maxLength={12} autoComplete="off" data-testid="purchase-other-charges" {...form.register("otherCharges")} />
        </Field>
        <Field label="Notes" optional error={errors.notes?.message} className="md:col-span-2">
          <Textarea rows={2} {...form.register("notes")} />
        </Field>
      </Card>
      {form.watch("supplierId") && <RateContractsPanel supplierId={form.watch("supplierId")} />}
      <Card className="flex flex-col gap-3">
        <SearchPicker
          label="Add a medicine"
          hint="Search by name, salt, code or barcode, then press Enter."
          placeholder="Search a medicine"
          testId="purchase-medicine-picker"
          text={medicineText}
          onTextChange={setMedicineText}
          hits={medicineQ ? medicines.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: i.manufacturerName })) : undefined}
          searching={medicines.isFetching}
          active={Boolean(medicineQ)}
          error={medicines.isError ? problemMessage(medicines.error, "Couldn't search the medicines.") : null}
          emptyText="No active medicine matches."
          onPick={addLine}
          inputRef={medicineInput}
        />
        {errors.lines?.message && <p role="alert" className="text-[12.5px] text-critical">{errors.lines.message}</p>}
        {lines.fields.length > 0 && (
          <ul onKeyDown={onLinesKey} className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
            {lines.fields.map((l, i) => (
              <PurchaseLineRow key={l.id} form={form} index={i} agreed={agreed.get(l.itemId)} onRemove={() => { lines.remove(i); medicineInput.current?.focus(); }} />
            ))}
          </ul>
        )}
        <p className="hidden text-[12.5px] text-ink-3 sm:block">F2 medicine · F3 supplier · F5 batch · F10 save · Ctrl+Delete remove line</p>
        <p className="text-[12.5px] text-ink-3">Rates are per pack and before GST. Tax and totals are worked out when you save.</p>
      </Card>
      <Button type="submit" className="self-start" loading={isSubmitting} data-testid="purchase-save">
        Save draft
      </Button>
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
