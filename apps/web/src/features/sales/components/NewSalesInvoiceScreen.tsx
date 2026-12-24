"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useFieldArray, Controller } from "react-hook-form";
import { Button, Callout, Card, Checkbox, Field, Input, PageHeader, Select } from "@marunthagam/ui";
import { salesInvoiceCreate, type SalesInvoiceCreateValues } from "@marunthagam/validation";
import { useBranches } from "@/features/branches/queries";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { usePickBatches } from "@/features/inventory/queries";
import { useCustomers } from "@/features/party/queries";
import { CreditStandingNote } from "@/features/credit/components/CreditStandingNote";
import { usePharmacists } from "@/features/compliance/queries";
import { useWholesaleOptions } from "@/features/wholesaleInvoice/queries";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import {
  useCreateSalesInvoice,
  usePostSalesInvoice,
  useSalesPrintOptions,
} from "../queries";
import { overStock, type PickedBatch } from "../stockCheck";

/** A select option can't have an empty value, so "no party" has its own. */
const WALK_IN = "walk-in";

const SALE_TYPES = [
  { value: "RETAIL", label: "Retail" },
  { value: "WHOLESALE", label: "Wholesale" },
];

/** `wholesale` (WHS-03, /wholesale/billing): the same invoice form opened as a wholesale (B2B, A4) invoice. The buyer's and the seller's drug licence numbers are taken from the party and the branch and printed on the invoice. */
export function NewSalesInvoiceScreen({ wholesale = false }: { wholesale?: boolean } = {}) {
  const router = useRouter();
  const eyebrow = useDocEyebrow(wholesale ? "Wholesale" : "Sales · Sales invoices");
  const permissions = usePermissions();
  const branches = useBranches(undefined, 0);
  const printOptions = useSalesPrintOptions();
  const customers = useCustomers({ q: "", active: true }, 0);
  const create = useCreateSalesInvoice();
  const idempotency = useIdempotencyKey();
  const post = usePostSalesInvoice();
  const [batchSearch, setBatchSearch] = useState("");
  const [formError, setFormError] = useState<string | null>(null);
  // The batches chosen so far: a later search must not lose their names or stock figures.
  const [picked, setPicked] = useState<Record<string, PickedBatch>>({});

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
      lines: [{ itemId: "", batchId: "", qty: "", discountPct: "", cashDiscountPct: "", specialDiscountPct: "", replacement: false }],
      charges: {},
    },
  });
  const branchId = form.watch("branchId");
  const pharmacists = usePharmacists(
    { status: "ACTIVE", branchId: branchId || undefined },
    0,
    Boolean(branchId),
  );
  const batches = usePickBatches(
    batchSearch.trim().length >= 2 ? batchSearch : undefined,
    branchId || undefined,
    0,
  );
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const canCreate = permissions.has("sales.invoice.create");
  const chargeOptions = useWholesaleOptions();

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

  if (!permissions.isPending && !canCreate) {
    return (
      <div className="flex flex-col gap-4" data-testid="new-invoice-denied">
        <PageHeader eyebrow={eyebrow} title={wholesale ? "Bulk billing" : "New sales invoice"} description="Create and post a sales invoice." />
        <Callout tone="warning">You don&rsquo;t have permission to create sales invoices.</Callout>
      </div>
    );
  }

  const partyOptions = [
    { value: WALK_IN, label: "Walk-in / no party" },
    ...(customers.data?.items ?? []).map((party: { id?: string; name?: string }) => ({
      value: party.id ?? "",
      label: party.name ?? "",
    })),
  ];
  const templateOptions = (printOptions.data ?? []).map((template) => ({
    value: template.code,
    label: `${template.name} (${template.paperSize})`,
  }));
  const branchOptions = (branches.data?.items ?? []).map((branch: { id?: string; name?: string }) => ({
    value: branch.id ?? "",
    label: branch.name ?? "",
  }));
  const pharmacistOptions = (pharmacists.data?.items ?? []).map((pharmacist) => ({
    value: pharmacist.id ?? "",
    label: `${pharmacist.name ?? ""} · ${pharmacist.regNo ?? ""}${pharmacist.councilStateName ? ` · ${pharmacist.councilStateName}` : ""}`,
  }));
  const batchRows = (batches.data?.items ?? []) as Array<{
    batchId?: string;
    itemId?: string;
    itemName?: string;
    batchNo?: string;
    mrp?: string;
    ptr?: string | null;
    qty?: string;
  }>;

  // A retailer pays the PTR (before GST), so a wholesale line shows it beside the MRP.
  const tradeSale = form.watch("saleType") === "WHOLESALE";
  const batchLabel = (batch: (typeof batchRows)[number]) => `${batch.itemName ?? "Medicine"} · ${batch.batchNo ?? ""} · MRP ₹${batch.mrp ?? "0"}${tradeSale && batch.ptr ? ` · PTR ₹${batch.ptr}` : ""} · stock ${batch.qty ?? "0"}`;
  const short = overStock(form.watch("lines"), picked);

  const busy = create.isPending || post.isPending;
  const cancel = (
    <Link href="/sales/invoices/" className="inline-flex h-[34px] items-center rounded-ctl bg-raised px-[13px] text-[13px] font-medium text-ink-2 shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover hover:text-ink pointer-coarse:h-10">
      Cancel
    </Link>
  );
  const submit = <Button type="submit" loading={busy} disabled={!canCreate}>Create and post</Button>;

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="new-invoice">
      <PageHeader eyebrow={eyebrow} title={wholesale ? "Bulk billing" : "New sales invoice"} actions={cancel} className="mb-3" />
      {formError && <Callout tone="critical">{formError}</Callout>}

      <Card className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <Field label="Branch" error={form.formState.errors.branchId?.message}>
          <Controller control={form.control} name="branchId" render={({ field }) => (
            <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branchOptions} placeholder="Choose a branch" />
          )} />
        </Field>
        <Field label="Pharmacist on duty" error={form.formState.errors.pharmacistId?.message}>
          <Controller control={form.control} name="pharmacistId" render={({ field }) => (
            <Select
              ref={field.ref}
              value={field.value}
              onValueChange={field.onChange}
              options={pharmacistOptions}
              placeholder={branchId ? "Choose pharmacist" : "Choose branch first"}
              disabled={!branchId || pharmacists.isPending}
            />
          )} />
        </Field>
        <Field label="Party / customer" className="sm:col-span-2">
          <Controller control={form.control} name="partyId" render={({ field }) => (
            <Select ref={field.ref} value={field.value || WALK_IN} onValueChange={(v) => field.onChange(v === WALK_IN ? "" : v)} options={partyOptions} />
          )} />
        </Field>
        <Field label="Sale type">
          <Controller control={form.control} name="saleType" render={({ field }) => (
            <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={SALE_TYPES} />
          )} />
        </Field>
        <Field label="Payment mode">
          <Input maxLength={50} placeholder="Cash, credit, UPI…" {...form.register("paymentMode")} />
        </Field>
        <div className="sm:col-span-full">
          <CreditStandingNote customerId={form.watch("partyId") ?? ""} />
        </div>
        <Field label="Print template" error={form.formState.errors.printTemplate?.message}>
          <Controller control={form.control} name="printTemplate" render={({ field }) => (
            <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={templateOptions} />
          )} />
        </Field>
      </Card>

      <Card className="flex flex-col gap-3">
        <div className="flex items-center justify-between gap-3">
          <div>
            <h2 className="text-[14px] font-medium text-ink">Lines</h2>
            <p className="text-[12.5px] text-ink-3">
              {tradeSale ? "Billed at the customer’s price list rate, else the batch’s PTR, plus GST." : "Billed at the MRP, which includes GST."}
            </p>
          </div>
          <Button type="button" variant="outline" size="sm" onClick={() => lines.append({ itemId: "", batchId: "", qty: "", discountPct: "", cashDiscountPct: "", specialDiscountPct: "", replacement: false })}>
            Add line
          </Button>
        </div>
        {branchId && (
          <Field label="Search stock batch" hint="Search by medicine, code or batch number.">
            <Input value={batchSearch} onChange={(event) => setBatchSearch(event.target.value)} placeholder="Type at least 2 characters" />
          </Field>
        )}
        {lines.fields.map((line, index) => (
          <div key={line.id} className="grid gap-3 border-t border-line pt-3 sm:grid-cols-6">
            <Field label="Batch" error={form.formState.errors.lines?.[index]?.batchId?.message} className="sm:col-span-2">
              <Select
                value={form.watch(`lines.${index}.batchId`) || ""}
                onValueChange={(batchId) => {
                  const batch = batchRows.find((row) => row.batchId === batchId);
                  form.setValue(`lines.${index}.batchId`, batchId, { shouldDirty: true });
                  if (batch) setPicked((all) => ({ ...all, [batchId]: { itemName: batch.itemName ?? "", batchNo: batch.batchNo ?? "", onHand: batch.qty ?? "0", label: batchLabel(batch) } }));
                  if (batch?.itemId) form.setValue(`lines.${index}.itemId`, batch.itemId, { shouldDirty: true });
                }}
                options={[
                  ...batchRows.map((batch) => ({ value: batch.batchId ?? "", label: batchLabel(batch) })),
                  ...Object.entries(picked)
                    .filter(([id]) => id === form.watch(`lines.${index}.batchId`) && !batchRows.some((row) => row.batchId === id))
                    .map(([id, p]) => ({ value: id, label: p.label })),
                ]}
                placeholder={branchId ? "Choose batch" : "Choose branch first"}
                disabled={!branchId}
              />
            </Field>
            <Field label="Quantity" error={form.formState.errors.lines?.[index]?.qty?.message ?? (short[index] || undefined)}>
              <Input inputMode="decimal" {...form.register(`lines.${index}.qty`)} />
            </Field>
            <Field label="Discount %"><Input inputMode="decimal" {...form.register(`lines.${index}.discountPct`)} /></Field>
            <Field label="Cash %"><Input inputMode="decimal" {...form.register(`lines.${index}.cashDiscountPct`)} /></Field>
            <Field label="Special %"><Input inputMode="decimal" {...form.register(`lines.${index}.specialDiscountPct`)} /></Field>
            <label className="flex items-center gap-2 text-[12.5px] text-ink-2 sm:col-span-4"><Checkbox {...form.register(`lines.${index}.replacement`)} data-testid="line-replacement" />Replaces returned goods (prints under Add replacement)</label>
            <Button type="button" variant="outline" size="sm" className="self-end" disabled={lines.fields.length === 1} onClick={() => lines.remove(index)}>
              Remove
            </Button>
          </div>
        ))}
      </Card>

      <div className="grid items-start gap-4 lg:grid-cols-2">
      <Card className="flex flex-col gap-3">
        <h2 className="text-[14px] font-medium text-ink">Tax options</h2>
        <label className="flex items-center gap-2 text-[13.5px] text-ink">
          <Checkbox {...form.register("compositionScheme")} />
          Composition scheme — bill of supply (OFF by default)
        </label>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="TCS %"><Input inputMode="decimal" {...form.register("tcsPct")} /></Field>
          <Field label="TCS amount"><Input inputMode="decimal" {...form.register("tcsAmount")} /></Field>
          <Field label="TDS %"><Input inputMode="decimal" {...form.register("tdsPct")} /></Field>
          <Field label="TDS amount"><Input inputMode="decimal" {...form.register("tdsAmount")} /></Field>
        </div>
      </Card>

      <Card className="flex flex-col gap-3" data-testid="invoice-charges">
        <h2 className="text-[14px] font-medium text-ink">Additional charges</h2>
        <p className="text-[12.5px] text-ink-3">{chargeOptions.data?.chargesGst === "NONE" ? "No GST is charged on these." : "GST is charged on these at the highest rate on the invoice."}</p>
        <div className="grid gap-3 sm:grid-cols-2">
          {(chargeOptions.data?.chargeKinds ?? []).map((k) => (
            <Field key={k.code} label={k.label ?? ""} error={form.formState.errors.charges?.[k.code ?? ""]?.message}>
              <Input inputMode="decimal" {...form.register(`charges.${k.code ?? ""}`)} data-testid={`charge-${k.code}`} />
            </Field>
          ))}
        </div>
      </Card>
      </div>

      <div className="sticky bottom-0 z-10 flex justify-end gap-2 border-t border-line bg-paper py-3">{submit}</div>
    </form>
  );
}
