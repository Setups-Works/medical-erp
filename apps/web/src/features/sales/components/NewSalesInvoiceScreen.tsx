"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useFieldArray, Controller } from "react-hook-form";
import { Button, Callout, Card, ConfirmDialog, Field, Input, PageHeader, Select, formatMoney } from "@marunthagam/ui";
import { salesInvoiceCreate, type SalesInvoiceCreateValues } from "@marunthagam/validation";
import { DocumentForm, countProblems } from "@/components/DocumentForm";
import { DocumentLines } from "@/components/DocumentLines";
import { FormSheet } from "@/components/FormSheet";
import { PickedParty } from "@/components/PickedParty";
import { useBranches } from "@/features/branches/queries";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { searchTerm } from "@/features/catalog/utils";
import { PharmacistForm } from "@/features/compliance/components/PharmacistForm";
import { usePharmacistOptions, usePharmacists } from "@/features/compliance/queries";
import { CreditStandingNote } from "@/features/credit/components/CreditStandingNote";
import { usePickBatches } from "@/features/inventory/queries";
import { usePartyTerms } from "@/features/party/groupQueries";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useLineItems } from "@/features/purchase/entryQueries";
import { useWholesaleOptions } from "@/features/wholesaleInvoice/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { estimateSale, packExpiry, qtyText, type BilledBatch } from "../invoiceTotals";
import { useCreateSalesInvoice, usePostSalesInvoice, useSalesPrintOptions } from "../queries";
import { overStock } from "../stockCheck";
import { SalesLineCard } from "./SalesLineCard";
import { SalesLinesGrid } from "./SalesLinesGrid";
import { SalesTotals } from "./SalesTotals";

const INVOICES_HREF = "/sales/invoices/";

const TAX_FIELDS = [
  ["tcsPct", "TCS %"],
  ["tcsAmount", "TCS amount"],
  ["tdsPct", "TDS %"],
  ["tdsAmount", "TDS amount"],
] as const;

const SALE_TYPES = [
  { value: "RETAIL", label: "Retail" },
  { value: "WHOLESALE", label: "Wholesale" },
];

/**
 * New sales invoice (/sales/invoices/new), laid out like Create purchase invoice: the bill's header, one search that adds
 * lines to a dense grid, then charges beside live totals. A pharmacist can be added from here (CMP-04) without losing the bill.
 * `wholesale` (WHS-03, /wholesale/billing): the same invoice form opened as a wholesale (B2B, A4) invoice. The buyer's and the seller's drug licence numbers are taken from the party and the branch and printed on the invoice.
 */
export function NewSalesInvoiceScreen({ wholesale = false }: { wholesale?: boolean } = {}) {
  const router = useRouter();
  const eyebrow = useDocEyebrow(wholesale ? "Wholesale" : "Sales · Sales invoices");
  const permissions = usePermissions();
  const branches = useBranches(undefined, 0);
  const printOptions = useSalesPrintOptions();
  const create = useCreateSalesInvoice();
  const idempotency = useIdempotencyKey();
  const post = usePostSalesInvoice();
  const [formError, setFormError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);
  const [addingPharmacist, setAddingPharmacist] = useState(false);
  // The batches chosen so far: a later search must not lose their names or stock figures.
  const [picked, setPicked] = useState<Record<string, BilledBatch>>({});
  const [partyName, setPartyName] = useState<string | null>(null);
  const [partyText, setPartyText] = useState("");
  const [batchText, setBatchText] = useState("");
  const partyInput = useRef<HTMLInputElement | null>(null);
  const batchInput = useRef<HTMLInputElement | null>(null);
  const wide = useMediaQuery("(min-width: 768px)");

  const form = useForm<SalesInvoiceCreateValues>({
    resolver: zodResolver(salesInvoiceCreate),
    defaultValues: {
      partyId: "",
      branchId: "",
      pharmacistId: "",
      saleType: wholesale ? "WHOLESALE" : "RETAIL",
      paymentMode: "",
      printTemplate: "A4",
      compositionScheme: false,
      tcsPct: "",
      tcsAmount: "",
      tdsPct: "",
      tdsAmount: "",
      lines: [],
      charges: {},
    },
  });
  const { errors, isDirty } = form.formState;
  const branchId = form.watch("branchId");
  const partyId = form.watch("partyId");
  const pharmacists = usePharmacists({ status: "ACTIVE", branchId: branchId || undefined }, 0, Boolean(branchId));
  const canAddPharmacist = permissions.has("compliance.pharmacist.manage");
  const pharmacistFormOptions = usePharmacistOptions(canAddPharmacist);

  const partyQ = searchTerm(useDebouncedValue(partyText));
  const customers = useCustomers({ q: partyQ, active: true }, 0);
  const batchQ = searchTerm(useDebouncedValue(batchText));
  const batches = usePickBatches(batchQ, branchId || undefined, 0, Boolean(batchQ && branchId));
  // While the search catches up with the typing, the last answer is for other text: Enter must never pick from it.
  const customerHits = searchTerm(partyText) === partyQ && !customers.isPlaceholderData ? customers.data?.items : undefined;
  // What can be sold comes first, so Enter never lands on an expired or empty batch while another will do.
  const batchHits = batchQ && searchTerm(batchText) === batchQ
    ? batches.data?.items?.map((b) => ({ ...b, blocked: b.expiryState === "EXPIRED" ? "This batch has expired." : qtyText(b.qty) === "0" ? "No stock left in this batch." : undefined }))
        .sort((x, y) => Number(Boolean(x.blocked)) - Number(Boolean(y.blocked)))
    : undefined;
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const canCreate = permissions.has("sales.invoice.create");
  const chargeOptions = useWholesaleOptions();
  const watched = form.watch("lines");
  const tradeSale = form.watch("saleType") === "WHOLESALE";
  const terms = usePartyTerms(partyId).data;
  const some = (v?: string) => (v && /[1-9]/.test(v) ? v : undefined);
  const usual = { discountPct: some(terms?.discountPct), cashDiscountPct: some(terms?.cashDiscountPct), specialDiscountPct: some(terms?.specialDiscountPct) };
  const { items, gstOf } = useLineItems(watched.map((l) => l.itemId));
  const estimate = estimateSale(watched, picked, usual, Object.values(form.watch("charges") ?? {}), tradeSale);
  const short = overStock(watched, picked);

  // The signed-in pharmacist comes first; anyone else on duty can still be chosen.
  const me = pharmacists.data?.items?.find((p) => p.mine)?.id;
  const { getValues, setValue } = form;
  useEffect(() => {
    if (me && !getValues("pharmacistId")) setValue("pharmacistId", me);
  }, [me, branchId, getValues, setValue]);

  // Another branch has other pharmacists and other stock, so what was chosen for the last one goes.
  const changeBranch = (id: string) => {
    if (!id || id === branchId) return;
    form.setValue("branchId", id, { shouldDirty: true, shouldValidate: true });
    form.setValue("pharmacistId", "");
    lines.replace([]);
    setPicked({});
  };
  // Start in the branch being worked in, or the only one there is.
  const branchItems = branches.data?.items ?? [];
  const startBranch = useActiveBranch().branch?.id ?? (branchItems.length === 1 ? branchItems[0]?.id : undefined);
  useEffect(() => {
    if (startBranch && !form.getValues("branchId")) form.setValue("branchId", startBranch);
  }, [form, startBranch]);

  const addLine = (batchId: string) => {
    const batch = batchHits?.find((b) => b.batchId === batchId);
    if (!batch?.itemId) return;
    if (batch.blocked) return setFormError(`${batch.itemName}, batch ${batch.batchNo}: ${batch.blocked} Choose another batch.`);
    setFormError(null);
    setBatchText("");
    const at = watched.findIndex((l) => l.batchId === batchId);
    if (at >= 0) return form.setFocus(`lines.${at}.qty`);
    const { itemName = "", batchNo = "", mrp = "0", qty = "0", expiryDate = "" } = batch;
    setPicked((all) => ({ ...all, [batchId]: { itemName, batchNo, mrp, expiryDate, onHand: qtyText(qty), label: `${itemName} · ${batchNo}` } }));
    lines.append({ itemId: batch.itemId, batchId, qty: "", discountPct: "", cashDiscountPct: "", specialDiscountPct: "", replacement: false }, { focusName: `lines.${lines.fields.length}.qty` });
  };
  const removeLine = (i: number) => {
    lines.remove(i);
    batchInput.current?.focus();
  };
  const changeParty = () => {
    setPartyName(null);
    setPartyText("");
    form.setValue("partyId", "", { shouldDirty: true });
    setTimeout(() => partyInput.current?.focus(), 0);
  };

  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    const short = overStock(values.lines, picked).find(Boolean);
    if (short) return setFormError(short);
    try {
      const result = await create.mutateAsync({
        idempotencyKey: idempotency.get(),
        body: {
          partyId: values.partyId || undefined,
          branchId: values.branchId,
          pharmacistId: values.pharmacistId,
          saleType: values.saleType,
          paymentMode: values.paymentMode || undefined,
          printTemplate: values.printTemplate,
          compositionScheme: values.compositionScheme,
          tcsPct: values.tcsPct || undefined,
          tcsAmount: values.tcsAmount || undefined,
          tdsPct: values.tdsPct || undefined,
          tdsAmount: values.tdsAmount || undefined,
          lines: values.lines.map((line) => ({
            itemId: line.itemId,
            batchId: line.batchId,
            qty: line.qty,
            discountPct: line.discountPct || undefined,
            cashDiscountPct: line.cashDiscountPct || undefined,
            specialDiscountPct: line.specialDiscountPct || undefined,
            replacement: line.replacement ? true : undefined,
          })),
          charges: Object.entries(values.charges ?? {}).filter(([, amount]) => amount.trim() !== "").map(([kind, amount]) => ({ kind, amount: amount.trim() })),
        },
      });
      const id = (result as { id: string }).id;
      await post.mutateAsync({ id, version: 0 });
      idempotency.reset();
      router.push(wholesale ? `/wholesale/invoices/detail/?id=${encodeURIComponent(id)}` : `/sales/invoices/detail/?id=${encodeURIComponent(id)}`);
    } catch (error) {
      setFormError(problemMessage(error, "Couldn't create or post this invoice."));
    }
  });

  // NAV-05: the transaction keys of KEYBOARD_SHORTCUTS.md; quiet while a drawer or dialog is over the form.
  useGridShortcuts(
    { item: () => batchInput.current?.focus(), party: () => (partyName ? changeParty() : partyInput.current?.focus()), save: () => void onSubmit(), newLine: () => batchInput.current?.focus() },
    !addingPharmacist && !leaving && !create.isPending && !post.isPending,
  );

  if (!permissions.isPending && !canCreate) {
    return (
      <div className="flex flex-col gap-4" data-testid="new-invoice-denied">
        <PageHeader eyebrow={eyebrow} title={wholesale ? "Bulk billing" : "New sales invoice"} description="Create and post a sales invoice." />
        <Callout tone="warning">You don&rsquo;t have permission to create sales invoices.</Callout>
      </div>
    );
  }

  const templateOptions = (printOptions.data ?? []).map((template) => ({
    value: template.code,
    label: `${template.name} (${template.paperSize})`,
  }));
  const branchOptions = branchItems.map((branch) => ({
    value: branch.id ?? "",
    label: branch.name ?? "",
  }));
  const pharmacistOptions = (pharmacists.data?.items ?? []).map((pharmacist) => ({
    value: pharmacist.id ?? "",
    label: `${pharmacist.name ?? ""} · ${pharmacist.regNo ?? ""}${pharmacist.councilStateName ? ` · ${pharmacist.councilStateName}` : ""}`,
  }));
  const noPharmacist = Boolean(branchId) && pharmacists.isSuccess && pharmacistOptions.length === 0;
  const busy = create.isPending || post.isPending;
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const cancel = () => (isDirty ? setLeaving(true) : router.push(INVOICES_HREF));

  return (
    <>
      <DocumentForm
        eyebrow={eyebrow}
        title={wholesale ? "Bulk billing" : "New sales invoice"}
        error={formError}
        onSubmit={(e) => void onSubmit(e)}
        onCancel={cancel}
        submitLabel="Create and post"
        saving={busy}
        canSubmit={canCreate}
        dirty={isDirty}
        problems={countProblems(errors)}
        keys="F2 medicine · F3 customer · Enter next cell · Ctrl+Delete remove line"
        data-testid="new-invoice"
      >
        <Card className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4">
          <div className="sm:col-span-2">
            {partyName ? (
              <PickedParty label="Party / customer" name={partyName} onChange={changeParty} testId="sales-party" />
            ) : (
              <SearchPicker
                label="Party / customer"
                hint="Leave empty for a walk-in."
                placeholder="Search by name, code, GSTIN or phone"
                testId="sales-party-picker"
                text={partyText}
                onTextChange={setPartyText}
                hits={customerHits?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: c.gstin }))}
                searching={customers.isFetching}
                active={Boolean(partyQ)}
                error={customers.isError ? problemMessage(customers.error, "Couldn't search the customers.") : null}
                emptyText="No active customer matches."
                inputRef={partyInput}
                floating
                onPick={(id) => {
                  setPartyName(customerHits?.find((c) => c.id === id)?.name ?? "");
                  form.setValue("partyId", id, { shouldDirty: true });
                  batchInput.current?.focus();
                }}
              />
            )}
            <div className="mt-1.5"><CreditStandingNote customerId={partyId} /></div>
          </div>
          <Field label="Branch" required error={errors.branchId?.message}>
            <Controller control={form.control} name="branchId" render={({ field }) => (
              <Select ref={field.ref} value={field.value} onValueChange={changeBranch} options={branchOptions} placeholder="Choose a branch" />
            )} />
          </Field>
          <div className="flex min-w-0 flex-col gap-1.5">
            <Field label="Pharmacist on duty" required error={errors.pharmacistId?.message}>
              <Controller control={form.control} name="pharmacistId" render={({ field }) => (
                <Select
                  ref={field.ref}
                  value={field.value}
                  // The select reports "" while a pharmacist just added is not in its list yet; that must not clear the choice.
                  onValueChange={(v) => v && field.onChange(v)}
                  options={pharmacistOptions}
                  placeholder={!branchId ? "Choose branch first" : noPharmacist ? "None saved yet" : "Choose pharmacist"}
                  disabled={!branchId || pharmacists.isPending || noPharmacist}
                />
              )} />
            </Field>
            {pharmacists.isError && <p role="alert" className="text-[12.5px] text-critical">{problemMessage(pharmacists.error, "Couldn't load the pharmacists.")}</p>}
            {noPharmacist && !canAddPharmacist && <p className="text-[12.5px] text-ink-3">No pharmacist is saved for this branch. Ask the business owner to add one in Compliance, Pharmacist details.</p>}
            {canAddPharmacist && (
              <Button type="button" variant={noPharmacist ? "outline" : "ghost"} size="sm" className="self-start" disabled={!pharmacistFormOptions.data} onClick={() => setAddingPharmacist(true)} data-testid="sales-add-pharmacist">
                Add pharmacist
              </Button>
            )}
          </div>
          <Field label="Sale type">
            <Controller control={form.control} name="saleType" render={({ field }) => (
              <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={SALE_TYPES} />
            )} />
          </Field>
          <Field label="Payment mode" error={errors.paymentMode?.message}>
            <Input maxLength={50} placeholder="Cash, credit, UPI…" {...form.register("paymentMode")} />
          </Field>
          <Field label="Print template" error={errors.printTemplate?.message}>
            <Controller control={form.control} name="printTemplate" render={({ field }) => (
              <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={templateOptions} />
            )} />
          </Field>
          <div className="flex min-w-0 flex-col gap-1.5">
            <span className="text-[12.5px] font-medium text-ink-2">Invoice number</span>
            <span className="flex min-h-9 items-center rounded-ctl bg-side px-3 text-[13.5px] text-ink">Assigned on posting</span>
          </div>
        </Card>

        <DocumentLines
          search={
              <SearchPicker
                label="Add a medicine"
                hint={branchId ? "Search by medicine, code or batch number, then press Enter." : "Choose the branch first."}
                placeholder="Search a medicine or batch"
                testId="sales-batch-picker"
                text={batchText}
                onTextChange={setBatchText}
                hits={batchHits?.map((b) => ({ id: b.batchId ?? "", title: b.itemName ?? "", code: b.batchNo, detail: `Exp ${packExpiry(b.expiryDate)} · MRP ${formatMoney(b.mrp)} · Stock ${qtyText(b.qty)}`, blocked: b.blocked }))}
                searching={batches.isFetching}
                active={Boolean(batchQ && branchId)}
                error={batches.isError ? problemMessage(batches.error, "Couldn't search the stock.") : null}
                emptyText="No batch in this branch matches."
                onPick={addLine}
                disabled={!branchId}
                inputRef={batchInput}
                floating
              />
          }
          count={`${lines.fields.length} ${lines.fields.length === 1 ? "line" : "lines"}`}
          note={tradeSale ? "Billed at the customer’s price list rate, else the batch’s PTR, plus GST." : "Billed at the MRP, which includes GST."}
          empty={lines.fields.length === 0 ? { title: "No items yet", text: "Search above to add the first medicine." } : undefined}
          error={linesError}
        >
          {wide ? (
            <SalesLinesGrid form={form} rows={lines.fields} picked={picked} items={items} gstOf={gstOf} short={short} amounts={estimate.amounts} usual={usual} onRemove={removeLine} onDone={() => batchInput.current?.focus()} />
          ) : (
            <ul className="flex flex-col divide-y divide-line border-t border-line">
              {lines.fields.map((l, i) => (
                <SalesLineCard key={l.id} form={form} index={i} batch={picked[l.batchId]} short={short[i]} amount={estimate.amounts[i]} usual={usual} onRemove={() => removeLine(i)} />
              ))}
            </ul>
          )}
        </DocumentLines>

        <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_400px]">
          <Card className="flex flex-col gap-4">
            <div data-testid="invoice-charges">
              <h2 className="text-[14px] font-medium text-ink">Additional charges</h2>
              <p className="mb-3 text-[12.5px] text-ink-3">{chargeOptions.data?.chargesGst === "NONE" ? "No GST is charged on these." : "GST is charged on these at the highest rate on the invoice."}</p>
              <div className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2">
                {(chargeOptions.data?.chargeKinds ?? []).map((k) => (
                  <Field key={k.code} label={k.label ?? ""} optional error={errors.charges?.[k.code ?? ""]?.message}>
                    <Input inputMode="decimal" autoComplete="off" placeholder="0.00" className="text-right font-mono" {...form.register(`charges.${k.code ?? ""}`)} data-testid={`charge-${k.code}`} />
                  </Field>
                ))}
              </div>
            </div>
            <div className="border-t border-line pt-4">
              <h2 className="text-[14px] font-medium text-ink">Tax options</h2>
              <p className="mb-3 text-[12.5px] text-ink-3">GST follows the company&rsquo;s registration: a composition or unregistered company bills without GST.</p>
              <div className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4">
                {TAX_FIELDS.map(([name, label]) => (
                  <Field key={name} label={label} error={errors[name]?.message}>
                    <Input inputMode="decimal" autoComplete="off" className="text-right font-mono" {...form.register(name)} />
                  </Field>
                ))}
              </div>
            </div>
          </Card>
          <SalesTotals estimate={estimate} lineCount={lines.fields.length} wholesale={tradeSale} />
        </div>
      </DocumentForm>

      {/* Outside the invoice form: React passes a submit in the drawer up to a parent form, which would post the invoice. */}
      <FormSheet open={addingPharmacist} title="Add pharmacist" onClose={() => setAddingPharmacist(false)}>
        {pharmacistFormOptions.data && (
          <PharmacistForm
            options={pharmacistFormOptions.data}
            onDone={(saved) => {
              setAddingPharmacist(false);
              if (saved?.id && (!saved.branchId || saved.branchId === branchId)) form.setValue("pharmacistId", saved.id, { shouldDirty: true, shouldValidate: true });
            }}
          />
        )}
      </FormSheet>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description="What you typed on this invoice will be lost."
        confirmLabel="Discard"
        cancelLabel="Keep editing"
        tone="destructive"
        onConfirm={() => router.push(INVOICES_HREF)}
      />
    </>
  );
}
