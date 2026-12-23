"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import type { ItemAddOptions, MedicineReferenceProduct } from "@meno/api-client";
import { Badge, Button, Callout, Checkbox, Field, FieldGroup, Icon, Input, Kbd, PageHeader, Select, Skeleton, SuggestInput, Tabs, TabsContent, TabsList, TabsTrigger, Textarea } from "@meno/ui";
import { barcodeKind, barcodeProblem, itemAddForm, type ItemAddForm } from "@meno/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useAddOptions, useCreateItem, useHsnTax, useMedicineReferenceProduct } from "../addQueries";
import { BARCODE_KIND_LABELS, NOTHING, emptyAddForm, firstErrorTab, formToCreateRequest, gstText, mrpHint, newMasterName, newMasterOptions, referenceToForm, type AddTab, type ReferenceField } from "../addUtils";
import { ItemPriceDefaults } from "./ItemPriceDefaults";
import { ItemStockDefaults } from "./ItemStockDefaults";
import { StagedPhotos } from "./StagedPhotos";
import { useAddItemImage } from "../imageQueries";
import { MedicineReferenceSearch } from "./MedicineReferenceSearch";
import { QuickCreateDialog, type QuickKind } from "./QuickCreateDialog";
import { itemHref } from "../utils";

const LIST = "/masters/items/";
const RX_OPTIONS = [
  { value: "UNSET", label: "Not set yet" },
  { value: "YES", label: "Yes, needs a prescription" },
  { value: "NO", label: "No" },
];

/** Error codes the API answers with that belong to one field. */
const API_FIELDS = {
  CATALOG_ITEM_CODE_TAKEN: "code",
  CATALOG_PREFERRED_SUPPLIER_INVALID: "supplier1",
  CATALOG_DISCOUNT_ORDER_INVALID: "saleDiscountPct",
  CATALOG_MARKUP_ORDER_INVALID: "minMarkupPct",
  CATALOG_LEAD_TIME_INVALID: "leadTimeDays",
  CATALOG_DEFAULT_WAREHOUSE_INVALID: "defaultInWarehouseId",
  CATALOG_SCHEDULE_UNKNOWN: "schedule",
  CATALOG_PACK_QUANTITY_INVALID: "packQuantity",
  CATALOG_DEPARTMENT_UNKNOWN: "department",
  CATALOG_NATURE_UNKNOWN: "nature",
  CATALOG_CATEGORY_NOT_FOUND: "categoryId",
  CATALOG_CLASS_NOT_FOUND: "therapeuticClassId",
  CATALOG_STORAGE_NOT_FOUND: "storageConditionId",
  CATALOG_UNIT_NOT_FOUND: "packUnitId",
  CATALOG_CATEGORY_INACTIVE: "categoryId",
  CATALOG_CLASS_INACTIVE: "therapeuticClassId",
  CATALOG_UNIT_INACTIVE: "packUnitId",
  CATALOG_UNIT_NAME_INVALID: "packUnitId",
  CATALOG_UNIT_CODE_TAKEN: "packUnitId",
  CATALOG_ITEM_BATCH_REQUIRED: "batchEnabled",
  CATALOG_ITEM_TAX_FROM_HSN: "taxRateId",
  CATALOG_ITEM_OWN_GST_NOT_ALLOWED: "taxRateId",
  TAX_RATE_NOT_FOUND: "taxRateId",
  CATALOG_ITEM_UNIT_PACK_REQUIRED: "packUnitId",
  CATALOG_ITEM_UNIT_SAME: "looseUnitId",
  CATALOG_ITEM_UNIT_NO_CONVERSION: "looseUnitId",
} as const;

/**
 * Add medicine (/masters/items/new, CAT-01 to CAT-04, CAT-14, CAT-25): the medicine, its product identity, pack and units,
 * schedule, HSN with the GST that comes from it (or its own rate for a non-pharma item) and its barcodes, saved in one
 * request. Only the name is required; schedule, Rx, HSN and GST can wait for the pharmacist. Ctrl+S saves, Esc leaves
 * (asking first when something was typed). Needs catalog.item.manage; the API checks every call.
 */
export function AddMedicineScreen() {
  const permissions = usePermissions();
  const options = useAddOptions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.manage");
  const header = <PageHeader eyebrow={<Link href={LIST} className="hover:text-ink">Medicines</Link>} title="Add medicine" className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to add medicines. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (options.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
          {problemMessage(options.error, "Couldn't load the lists for this form.")}
        </Callout>
      </div>
    );
  }
  if (options.isPending || permissions.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-64" />
      </div>
    );
  }
  return (
    <div className="flex flex-col gap-4">
      {header}
      <AddForm options={options.data} />
    </div>
  );
}

/** The last choice of a dropdown that can create its own entries without leaving the page. */
const ADD_NEW = "__ADD_NEW__";
const withNew = (list: { value: string; label: string }[], noun: string) => [...list, { value: ADD_NEW, label: `+ Add new ${noun}…` }];

const choose = (list: { value: string; label: string }[], none: string) => [{ value: NOTHING, label: none }, ...list];

function AddForm({ options }: { options: ItemAddOptions }) {
  const router = useRouter();
  // Opened from an unknown scan at the counter (CAT-22): the code is filled, and the reference medicine picked there is applied.
  const params = useSearchParams();
  const scannedCode = params.get("barcode")?.trim() ?? "";
  const pickedReference = params.get("reference") ?? "";
  const scannedProduct = useMedicineReferenceProduct();
  const create = useCreateItem();
  const addPhoto = useAddItemImage();
  // Photos wait here until the medicine has an id; `saved` is set when the medicine exists but some photos did not upload.
  const [photos, setPhotos] = useState<File[]>([]);
  const [saved, setSaved] = useState<string | null>(null);
  const [tab, setTab] = useState<AddTab>("details");
  const [formError, setFormError] = useState<string | null>(null);
  // Which "Add new…" dialog is open and the form field it fills once the new row exists.
  const [quick, setQuick] = useState<{ kind: QuickKind; field: "categoryId" | "therapeuticClassId" | "storageConditionId" | "packUnitId" | "looseUnitId" } | null>(null);
  const [leaving, setLeaving] = useState(false);
  const [barcodeDraft, setBarcodeDraft] = useState("");
  const [barcodeError, setBarcodeError] = useState<string | null>(null);
  const formRef = useRef<HTMLFormElement>(null);
  // Set when the form was pre-filled from the medicine reference (CAT-24): the reference id is saved as the medicine's
  // source, and each filled field keeps a note until the user changes it.
  const [reference, setReference] = useState<{ id: string; name: string; mrp: string | null; filled: Partial<Record<ReferenceField, string>> } | null>(null);
  const form = useForm<ItemAddForm>({ resolver: zodResolver(itemAddForm), defaultValues: scannedCode ? { ...emptyAddForm, barcodes: [{ code: scannedCode }] } : emptyAddForm });
  const codes = useFieldArray({ control: form.control, name: "barcodes" });
  const { errors, isDirty, isSubmitting } = form.formState;

  const department = form.watch("department");
  const hsn = form.watch("hsnCode").trim();
  // A typed manufacturer that isn't in the list is added with the medicine (CAT-29): say so before saving.
  const typedMaker = form.watch("manufacturerName").trim().replace(/\s+/g, " ");
  const newMaker = typedMaker !== "" && !(options.manufacturers ?? []).some((m) => (m.name ?? "").toLowerCase() === typedMaker.toLowerCase()) ? typedMaker : null;
  const generate = form.watch("generateBarcode");
  const hsnTax = useHsnTax(hsn);
  const mapped = hsnTax.data?.mapped === true;
  const pharma = department === "PHARMA";
  const max = options.maxBarcodes ?? 20;

  const departments = choose((options.departments ?? []).map((d) => ({ value: d.code ?? "", label: d.label ?? "" })), "Not set");
  const natures = (options.natures ?? []).map((d) => ({ value: d.code ?? "", label: d.label ?? "" }));
  const categoryOptions = (list: ItemAddOptions["categories"], none: string) => {
    const rows = list ?? [];
    const tops = rows.filter((r) => !r.parentId);
    return choose(tops.flatMap((t) => [{ value: t.id ?? "", label: t.name ?? "" }, ...rows.filter((r) => r.parentId === t.id).map((c) => ({ value: c.id ?? "", label: `${t.name} › ${c.name}` }))]), none);
  };
  const unitOptions = (none: string) => choose((options.units ?? []).map((u) => ({ value: u.id ?? "", label: `${u.name} (${u.code})` })), none);
  const schedules = choose((options.schedules ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" })), "Not set yet");
  const rates = choose((options.taxRates ?? []).map((r) => ({ value: r.id ?? "", label: r.label ?? "" })), "No own rate");

  const onSubmit = form.handleSubmit(
    async (v) => {
      setFormError(null);
      if (saved) return router.push(itemHref(saved));
      try {
        const created = await create.mutateAsync({ ...formToCreateRequest(v), referenceId: reference?.id });
        const id = created.item?.id ?? "";
        const failed: string[] = [];
        for (const file of photos) {
          try {
            await addPhoto.mutateAsync({ itemId: id, file });
          } catch {
            failed.push(file.name);
          }
        }
        if (failed.length > 0) {
          // The medicine is saved; staying here keeps the message and stops a second save from adding it twice.
          setSaved(id);
          setFormError(`The medicine was saved, but ${failed.length === 1 ? "this photo" : "these photos"} couldn't be added: ${failed.join(", ")}. Open the medicine to add ${failed.length === 1 ? "it" : "them"} again.`);
          return;
        }
        router.push(itemHref(id));
      } catch (e) {
        const message = applyApiError(e, form.setError, API_FIELDS);
        setFormError(message);
        const tabOfError = firstErrorTab(Object.keys(form.formState.errors));
        if (tabOfError) setTab(tabOfError);
      }
    },
    (invalid) => {
      setFormError("Some details need a fix. Check the highlighted fields.");
      const tabOfError = firstErrorTab(Object.keys(invalid));
      if (tabOfError) setTab(tabOfError);
    },
  );

  const leave = () => (isDirty ? setLeaving(true) : router.push(LIST));

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") {
        e.preventDefault();
        formRef.current?.requestSubmit();
      } else if (e.key === "Escape" && !e.defaultPrevented && !document.querySelector("[role=listbox]")) {
        if (isDirty) setLeaving(true);
        else router.push(LIST);
      }
    };
    const onUnload = (e: BeforeUnloadEvent) => {
      if (isDirty) e.preventDefault();
    };
    window.addEventListener("keydown", onKey);
    window.addEventListener("beforeunload", onUnload);
    return () => {
      window.removeEventListener("keydown", onKey);
      window.removeEventListener("beforeunload", onUnload);
    };
  }, [isDirty, router]);

  /** Fills the form from a picked reference product; every value stays editable and the pharmacist-only fields stay empty. */
  const applyReference = (p: MedicineReferenceProduct) => {
    const filled = referenceToForm(p, { categories: options.categories, therapeuticClasses: options.therapeuticClasses, units: options.units });
    for (const [field, value] of Object.entries(filled) as [ReferenceField, string][]) {
      // New names wait for the effect below: their dropdown choice has to exist first.
      if (newMasterName(value) === undefined) form.setValue(field, value, { shouldDirty: true, shouldValidate: true });
    }
    setReference({ id: p.productId ?? "", name: p.name ?? "", mrp: mrpHint(p.mrp), filled });
    setFormError(null);
  };
  const setValue = form.setValue;
  useEffect(() => {
    for (const [field, value] of Object.entries(reference?.filled ?? {}) as [ReferenceField, string][]) {
      if (newMasterName(value) !== undefined) setValue(field, value, { shouldDirty: true, shouldValidate: true });
    }
  }, [reference, setValue]);
  const loadScanned = scannedProduct.mutate;
  const applyLatest = useRef(applyReference);
  useEffect(() => {
    applyLatest.current = applyReference;
  });
  useEffect(() => {
    if (pickedReference) loadScanned(pickedReference, { onSuccess: (p) => applyLatest.current(p) });
  }, [pickedReference, loadScanned]);
  const marked = (field: ReferenceField) => (reference && reference.filled[field] !== undefined && form.watch(field) === reference.filled[field] ? "Filled from the medicine reference. Check it and edit if it is wrong." : undefined);

  /** Choices for a master the reference named that isn't in the lists yet; it is added with the medicine. */
  const newChoices = (field: "categoryId" | "therapeuticClassId" | "packUnitId") => newMasterOptions(reference?.filled[field], form.watch(field));
  const masterHint = (field: "categoryId" | "therapeuticClassId" | "packUnitId") => {
    const name = newMasterName(form.watch(field));
    return name ? `Will be created: ${name}` : marked(field);
  };

  const addBarcode = () => {
    const code = barcodeDraft.trim();
    if (!code) return;
    const problem = barcodeProblem(code);
    if (problem) return setBarcodeError(problem);
    if (codes.fields.some((f) => f.code.toLowerCase() === code.toLowerCase())) return setBarcodeError(`The barcode ${code} is listed twice.`);
    if (codes.fields.length + (generate ? 1 : 0) >= max) return setBarcodeError(`A medicine can have up to ${max} barcodes.`);
    codes.append({ code });
    setBarcodeDraft("");
    setBarcodeError(null);
  };

  return (
    <form ref={formRef} onSubmit={onSubmit} noValidate className="flex flex-col gap-6" data-testid="add-item-form">
      <p className="text-[12.5px] text-ink-3">Only the name is needed to save. The schedule, HSN and GST can wait for the pharmacist and the accountant. Every change is recorded in the audit report.</p>
      {formError && <Callout tone="critical">{formError}</Callout>}
      {scannedCode && <Callout tone="info" data-testid="add-scanned-code">The scanned barcode <span className="font-mono">{scannedCode}</span> is filled in under Stock &amp; barcodes.</Callout>}

      <Tabs value={tab} onValueChange={(v) => setTab(v as AddTab)}>
        <TabsList aria-label="Medicine details">
          <TabsTrigger value="details">Details</TabsTrigger>
          <TabsTrigger value="pharmacy">Pharmacy</TabsTrigger>
          <TabsTrigger value="tax">Pricing &amp; tax</TabsTrigger>
          <TabsTrigger value="stock">Stock &amp; barcodes</TabsTrigger>
        </TabsList>

        <TabsContent value="details" forceMount hidden={tab !== "details"}>
          <FieldGroup title="Identity">
            <div className="grid gap-4 md:grid-cols-2">
              <Field label="Medicine name" error={errors.name?.message} hint={marked("name") ?? "Type a brand or salt: matches from the medicine reference fill the rest of the form. Or just type the name."} required className="md:col-span-2">
                <Controller control={form.control} name="name" render={({ field }) => <MedicineReferenceSearch value={field.value} onChange={field.onChange} onBlur={field.onBlur} onPick={applyReference} />} />
              </Field>
              {reference && (
                <Callout tone="info" className="md:col-span-2" data-testid="reference-picked">
                  Filled from <span className="font-medium">{reference.name}</span>. Check each marked field before you save; the barcode, HSN, GST and schedule are still yours to enter. Saving also adds the brand, manufacturer, category, therapeutic class, pack unit and salts that aren&rsquo;t in your masters yet.
                  {reference.mrp && <> The reference MRP is {reference.mrp}; it is only a hint, enter the real MRP when you receive stock.</>}
                </Callout>
              )}
              <Field label="Print name" error={errors.printName?.message} hint={marked("printName") ?? "Shorter name for bills. Leave blank to print the medicine name."} optional>
                <Input autoComplete="off" {...form.register("printName")} />
              </Field>
              <Field label="Marketed by" error={errors.marketedBy?.message} hint="The company that sells it, if that is not the manufacturer. A new one is added when you save." optional>
                <Input autoComplete="off" {...form.register("marketedBy")} />
              </Field>
              <Field label="Code" error={errors.code?.message} hint="Your own short code. Letters, digits, / _ or -." optional>
                <Input autoComplete="off" className="font-mono" {...form.register("code")} />
              </Field>
              <Field label="Brand" error={errors.brand?.message} hint={marked("brand") ?? "A new brand is added to your brands when you save."} optional>
                <Input autoComplete="off" {...form.register("brand")} />
              </Field>
              <Field label="Generic name" error={errors.genericName?.message} hint={marked("genericName")} optional>
                <Input autoComplete="off" {...form.register("genericName")} />
              </Field>
              <Field label="Manufacturer" error={errors.manufacturerName?.message} hint={marked("manufacturerName") ?? (newMaker ? `Will be created: ${newMaker}` : "Pick one or type a new name to add it.")} optional className="md:col-span-2">
                <Controller control={form.control} name="manufacturerName" render={({ field }) => <SuggestInput ref={field.ref} name={field.name} value={field.value} onChange={field.onChange} onBlur={field.onBlur} suggestions={(options.manufacturers ?? []).map((m) => m.name ?? "")} autoComplete="off" />} />
              </Field>
            </div>
          </FieldGroup>
          <FieldGroup title="Classification" className="mt-6">
            <div className="grid gap-4 md:grid-cols-2">
              <Field label="Department" error={errors.department?.message} hint="Non-pharma departments may carry their own GST rate." optional>
                <Controller control={form.control} name="department" render={({ field }) => <Select ref={field.ref} value={field.value || NOTHING} onValueChange={(v) => field.onChange(v === NOTHING ? "" : v)} options={departments} />} />
              </Field>
              <Field label="Nature of product" error={errors.nature?.message}>
                <Controller control={form.control} name="nature" render={({ field }) => <Select ref={field.ref} value={field.value || "GOODS"} onValueChange={field.onChange} options={natures} />} />
              </Field>
              <Field label="Category" error={errors.categoryId?.message} hint={masterHint("categoryId")} optional>
                <Controller control={form.control} name="categoryId" render={({ field }) => <Select ref={field.ref} value={field.value || NOTHING} onValueChange={(v) => (v === ADD_NEW ? setQuick({ kind: "category", field: "categoryId" }) : field.onChange(v === NOTHING ? "" : v))} options={withNew([...categoryOptions(options.categories, "None"), ...newChoices("categoryId")], "category")} />} />
              </Field>
              <Field label="Therapeutic class" error={errors.therapeuticClassId?.message} hint={masterHint("therapeuticClassId")} optional>
                <Controller control={form.control} name="therapeuticClassId" render={({ field }) => <Select ref={field.ref} value={field.value || NOTHING} onValueChange={(v) => (v === ADD_NEW ? setQuick({ kind: "therapeuticClass", field: "therapeuticClassId" }) : field.onChange(v === NOTHING ? "" : v))} options={withNew([...categoryOptions(options.therapeuticClasses, "None"), ...newChoices("therapeuticClassId")], "therapeutic class")} />} />
              </Field>
              <Field label="Remarks" error={errors.remarks?.message} hint={marked("remarks")} optional className="md:col-span-2">
                <Textarea rows={2} {...form.register("remarks")} />
              </Field>
              <div className="md:col-span-2">
                <span className="mb-1 block text-[13px] font-medium text-ink">Photos</span>
                <StagedPhotos files={photos} onChange={setPhotos} maxPerItem={options.maxImages ?? 0} maxBytes={options.maxImageBytes ?? 0} />
              </div>
              <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10 md:col-span-2">
                <Checkbox className="mt-0.5" {...form.register("active")} />
                <span>
                  <span className="block">Active</span>
                  <span className="block text-[12.5px] text-ink-3">Inactive medicines stay in old bills and reports but aren&rsquo;t offered for new ones.</span>
                </span>
              </label>
            </div>
          </FieldGroup>
        </TabsContent>

        <TabsContent value="pharmacy" forceMount hidden={tab !== "pharmacy"}>
          <FieldGroup title="Pharmacy" description="Composition, form, pack and schedule. A pharmacist should confirm the schedule before the medicine is sold.">
            <div className="grid gap-4 md:grid-cols-2">
              <Field label="Composition" error={errors.composition?.message} hint={marked("composition") ?? "Salts and strength, for example Paracetamol (650mg)."} optional className="md:col-span-2">
                <Textarea rows={2} {...form.register("composition")} />
              </Field>
              <Field label="Dosage form" error={errors.dosageForm?.message} hint={marked("dosageForm")} optional>
                <Controller control={form.control} name="dosageForm" render={({ field }) => <SuggestInput ref={field.ref} name={field.name} value={field.value} onChange={field.onChange} onBlur={field.onBlur} suggestions={options.dosageForms ?? []} autoComplete="off" />} />
              </Field>
              <Field label="Pack type" error={errors.packType?.message} hint={marked("packType") ?? "Strip, bottle, tube…"} optional>
                <Input autoComplete="off" {...form.register("packType")} />
              </Field>
              <Field label="Units in a pack" error={errors.packQuantity?.message} hint={marked("packQuantity")} optional>
                <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register("packQuantity")} />
              </Field>
              <Field label="Pack label" error={errors.packLabel?.message} hint={marked("packLabel") ?? "As printed, for example strip of 15 tablets."} optional>
                <Input autoComplete="off" {...form.register("packLabel")} />
              </Field>
              <Field label="Schedule" error={errors.schedule?.message}>
                <Controller control={form.control} name="schedule" render={({ field }) => <Select ref={field.ref} value={field.value || NOTHING} onValueChange={(v) => field.onChange(v === NOTHING ? "" : v)} options={schedules} />} />
              </Field>
              <Field label="Prescription required" error={errors.rxRequired?.message}>
                <Controller control={form.control} name="rxRequired" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={RX_OPTIONS} />} />
              </Field>
              <Field label="Storage condition" error={errors.storageConditionId?.message} optional>
                <Controller control={form.control} name="storageConditionId" render={({ field }) => <Select ref={field.ref} value={field.value || NOTHING} onValueChange={(v) => (v === ADD_NEW ? setQuick({ kind: "storage", field: "storageConditionId" }) : field.onChange(v === NOTHING ? "" : v))} options={withNew(choose((options.storageConditions ?? []).map((s) => ({ value: s.id ?? "", label: s.name ?? "" })), "None"), "storage condition")} />} />
              </Field>
              <Field label="Shelf life (months)" error={errors.shelfLifeMonths?.message} hint="Helps check batch expiry at purchase." optional>
                <Input inputMode="numeric" autoComplete="off" className="font-mono" {...form.register("shelfLifeMonths")} />
              </Field>
              <Field label="Warranty (months)" error={errors.warrantyMonths?.message} hint="Only for devices such as BP monitors." optional>
                <Input inputMode="numeric" autoComplete="off" className="font-mono" {...form.register("warrantyMonths")} />
              </Field>
            </div>
          </FieldGroup>
        </TabsContent>

        <TabsContent value="tax" forceMount hidden={tab !== "tax"}>
          <FieldGroup title="GST" description="The GST rate is shown from the HSN code, never typed. A non-pharma item whose HSN has no rate yet can take one of your own rates.">
            <div className="grid gap-4 md:grid-cols-2">
              <Field label="HSN code" error={errors.hsnCode?.message} hint="4, 6 or 8 digits." optional>
                <Input inputMode="numeric" autoComplete="off" className="font-mono" {...form.register("hsnCode")} data-testid="add-hsn" />
              </Field>
              <div className="flex flex-col gap-1.5" data-testid="add-gst">
                <span className="text-[13px] font-medium text-ink">GST from the HSN</span>
                {!/^[0-9]{4}([0-9]{2}){0,2}$/.test(hsn) ? (
                  <p className="text-[13px] text-ink-3">Enter an HSN code to see its GST rate.</p>
                ) : hsnTax.isPending ? (
                  <Skeleton className="h-5 w-40" />
                ) : mapped ? (
                  <p className="flex items-center gap-2 text-[13.5px] text-ink"><Badge tint="green">{gstText({ source: "HSN", rate: hsnTax.data?.rate, cess: hsnTax.data?.cess })}</Badge> from the GST configuration</p>
                ) : (
                  <p className="text-[13px] text-ink-3">This HSN has no GST rate yet. The accountant adds it under GST configuration.</p>
                )}
              </div>
              {!mapped && !pharma && department !== "" && (
                <Field label="Own GST rate" error={errors.taxRateId?.message} hint="For non-pharma items whose HSN has no rate (FMCG, surgical, cosmetics)." optional>
                  <Controller control={form.control} name="taxRateId" render={({ field }) => <Select ref={field.ref} value={field.value || NOTHING} onValueChange={(v) => field.onChange(v === NOTHING ? "" : v)} options={rates} />} />
                </Field>
              )}
              <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10 md:col-span-2">
                <Checkbox className="mt-0.5" {...form.register("taxInclusive")} />
                <span>
                  <span className="block">Price includes GST</span>
                  <span className="block text-[12.5px] text-ink-3">The MRP already contains the tax, which is how medicine MRPs are printed.</span>
                </span>
              </label>
            </div>
          </FieldGroup>
          <ItemPriceDefaults form={form} />
        </TabsContent>

        <TabsContent value="stock" forceMount hidden={tab !== "stock"}>
          <FieldGroup title="Units" description="Loose sale needs a conversion between the pack unit and the loose unit under Unit conversion.">
            <div className="grid gap-4 md:grid-cols-2">
              <Field label="Pack unit" error={errors.packUnitId?.message} hint={masterHint("packUnitId")} optional>
                <Controller control={form.control} name="packUnitId" render={({ field }) => <Select ref={field.ref} value={field.value || NOTHING} onValueChange={(v) => (v === ADD_NEW ? setQuick({ kind: "unit", field: "packUnitId" }) : field.onChange(v === NOTHING ? "" : v))} options={withNew([...unitOptions("None"), ...newChoices("packUnitId")], "unit")} />} />
              </Field>
              <Field label="Loose unit" error={errors.looseUnitId?.message} optional>
                <Controller control={form.control} name="looseUnitId" render={({ field }) => <Select ref={field.ref} value={field.value || NOTHING} onValueChange={(v) => (v === ADD_NEW ? setQuick({ kind: "unit", field: "looseUnitId" }) : field.onChange(v === NOTHING ? "" : v))} options={withNew(unitOptions("None"), "unit")} />} />
              </Field>
              <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
                <Checkbox className="mt-0.5" {...form.register("barcodeEnabled")} />
                <span className="block">Scan by barcode</span>
              </label>
              <div>
                <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
                  <Checkbox className="mt-0.5" disabled={pharma} checked={pharma ? true : undefined} {...form.register("batchEnabled")} />
                  <span className="block">Track by batch{pharma ? " (always on for pharma)" : ""}</span>
                </label>
                {errors.batchEnabled?.message && <p className="text-[12.5px] text-critical">{errors.batchEnabled.message}</p>}
              </div>
            </div>
          </FieldGroup>

          <ItemStockDefaults form={form} />

          <FieldGroup title="Barcodes" description="Scan or type the code on the pack. EAN-8, UPC-A, EAN-13 and GTIN-14 need a right check digit. The same barcode can't be on two medicines." className="mt-6">
            <div className="flex flex-col gap-3" data-testid="add-barcodes">
              <div className="flex flex-col gap-1.5">
                <div className="flex gap-2">
                  <Input
                    value={barcodeDraft}
                    onChange={(e) => { setBarcodeDraft(e.target.value); setBarcodeError(null); }}
                    onKeyDown={(e) => {
                      // A scanner ends with Enter: add the code instead of saving the whole form.
                      if (e.key === "Enter") {
                        e.preventDefault();
                        addBarcode();
                      }
                    }}
                    placeholder="Scan or type a barcode"
                    aria-label="Barcode"
                    autoComplete="off"
                    className="font-mono sm:max-w-[320px]"
                    data-testid="add-barcode-input"
                  />
                  <Button type="button" variant="outline" onClick={addBarcode} data-testid="add-barcode">Add barcode</Button>
                </div>
                {barcodeError && <p className="text-[12.5px] text-critical" role="alert" data-testid="add-barcode-error">{barcodeError}</p>}
                {typeof errors.barcodes?.message === "string" && <p className="text-[12.5px] text-critical">{errors.barcodes.message}</p>}
              </div>
              {codes.fields.length > 0 && (
                <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
                  {codes.fields.map((f, i) => (
                    <li key={f.id} className="flex items-center gap-3 px-4 py-2">
                      <span className="font-mono text-[13px] text-ink">{f.code}</span>
                      <Badge tint="slate">{BARCODE_KIND_LABELS[barcodeKind(f.code)]}</Badge>
                      {errors.barcodes?.[i]?.code?.message && <span className="text-[12.5px] text-critical">{errors.barcodes[i]?.code?.message}</span>}
                      <Button type="button" variant="ghost" size="sm" className="ml-auto" onClick={() => codes.remove(i)} aria-label={`Remove barcode ${f.code}`}>Remove</Button>
                    </li>
                  ))}
                </ul>
              )}
              <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
                <Checkbox className="mt-0.5" {...form.register("generateBarcode")} data-testid="add-generate" />
                <span>
                  <span className="block">Make a barcode for this medicine</span>
                  <span className="block text-[12.5px] text-ink-3">For loose or repacked items with no manufacturer barcode: an EAN-13 starting with 2, from your own counter.</span>
                </span>
              </label>
            </div>
          </FieldGroup>
        </TabsContent>
      </Tabs>

      <div className="sticky bottom-0 -mx-4 flex flex-wrap items-center justify-end gap-2 border-t border-line bg-paper px-4 py-3">
        {leaving ? (
          <>
            <p className="mr-auto text-[13px] text-ink-2">You have unsaved changes. Leave without saving?</p>
            <Button variant="ghost" onClick={() => setLeaving(false)}>Keep editing</Button>
            <Button variant="outline" onClick={() => router.push(LIST)} data-testid="add-discard">Discard</Button>
          </>
        ) : (
          <>
            <Button variant="ghost" onClick={leave}>
              Cancel <Kbd className="ml-1 hidden sm:inline-flex">Esc</Kbd>
            </Button>
            <Button type="submit" loading={isSubmitting} title="Save · Ctrl+S" data-testid="add-save">
              <Icon name="check" />
              {saved ? "Open medicine" : "Add medicine"}
            </Button>
          </>
        )}
      </div>
    {quick && (
        <QuickCreateDialog
          kind={quick.kind}
          onClose={() => setQuick(null)}
          // One tick later, so the dropdown has the new option mounted before it is asked to show it.
          onCreated={(id) => setTimeout(() => form.setValue(quick.field, id, { shouldDirty: true, shouldValidate: true }), 0)}
        />
      )}
    </form>
  );
}
