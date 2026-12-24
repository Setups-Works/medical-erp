"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type ItemAddOptions, type ItemDetail, type MedicineReferenceProduct } from "@marunthagam/api-client";
import { useKeyText, Badge, Button, Callout, Checkbox, Field, FieldGroup, Icon, Input, Kbd, PageHeader, Select, Skeleton, SuggestInput, Textarea } from "@marunthagam/ui";
import { itemForm, type ItemForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useAddOptions } from "../addQueries";
import { ADD_NEW, NOTHING, blanksFrom, choose, groupChoices, newMasterName, newMasterOptions, referenceToForm, unitChoices, withNew, type EditFillField } from "../addUtils";
import { useItem, useUpdateItem } from "../queries";
import { NO_SCHEDULE, formToItemRequest, itemToForm, scheduleBadge } from "../utils";
import { HsnCodeInput } from "./HsnCodeInput";
import { HsnFetch } from "@/features/gst/components/HsnFetch";
import { MedicineReferenceSearch } from "./MedicineReferenceSearch";
import { QuickCreateDialog, type QuickKind } from "./QuickCreateDialog";

const LIST = "/masters/items/";
type GroupField = "categoryId" | "therapeuticClassId" | "packUnitId";
const RX_OPTIONS = [
  { value: "UNSET", label: "Not set yet" },
  { value: "YES", label: "Yes, needs a prescription" },
  { value: "NO", label: "No" },
];

/**
 * Edit medicine (/masters/items/[id]/edit, CAT-01), served at /masters/items/edit?id= because the static export
 * can't pre-render ids (ADR-0003). Changes every detail the medicine master holds today; the API audits each save
 * with before / after values, and adds the brand, companies, category, class, unit and salts that are new. Picking a
 * match from the medicine reference fills only the empty fields. Ctrl+S saves, Esc goes back (asking first when there are unsaved changes). Needs
 * catalog.item.manage; the API checks every call.
 */
export function EditMedicineScreen() {
  const id = useSearchParams().get("id") ?? "";
  const permissions = usePermissions();
  const item = useItem(id);
  const options = useAddOptions();
  // Here, not in the form: a save bumps the version, which remounts the form (keyed by it) and would drop the notice.
  const [savedVersion, setSavedVersion] = useState<number | null>(null);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.manage");

  const header = <PageHeader eyebrow={<Link href={LIST} className="hover:text-ink">Medicines</Link>} title={item.data?.name ?? "Edit medicine"} className="mb-0" />;

  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">Pick a medicine from the list to edit it.</Callout>
      </div>
    );
  }
  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change medicines. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (item.isError || options.isError) {
    const notFound = isApiError(item.error) && item.error.status === 404;
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone="critical"
          action={
            !notFound && (
              <Button variant="outline" size="sm" onClick={() => void Promise.all([item.refetch(), options.refetch()])}>
                Try again
              </Button>
            )
          }
        >
          {notFound ? "This medicine doesn't exist. It may have been removed, or the link is wrong." : problemMessage(item.error ?? options.error, "Couldn't load this medicine.")}
        </Callout>
      </div>
    );
  }
  if (item.isPending || options.isPending || permissions.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-64" />
        <Skeleton className="h-64" />
      </div>
    );
  }

  // Keyed by version: after a save (or a reload after a conflict) the form starts from the stored values.
  return (
    <div className="flex flex-col gap-4">
      {header}
      <MedicineForm
        key={item.data.version}
        item={item.data}
        options={options.data}
        saved={savedVersion !== null && savedVersion === item.data.version}
        onSaved={setSavedVersion}
        onReload={() => void Promise.all([item.refetch(), options.refetch()])}
      />
    </div>
  );
}

function MedicineForm({ item, options, saved, onSaved, onReload }: { item: ItemDetail; options: ItemAddOptions; saved: boolean; onSaved: (version: number) => void; onReload: () => void }) {
  const keyText = useKeyText();
  const router = useRouter();
  const save = useUpdateItem();
  const [formError, setFormError] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const formRef = useRef<HTMLFormElement>(null);
  const form = useForm<ItemForm>({ resolver: zodResolver(itemForm), defaultValues: itemToForm(item) });
  const { errors, isDirty, isSubmitting } = form.formState;

  const schedules = [{ value: NO_SCHEDULE, label: "Not set yet" }, ...(options.schedules ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))];
  const makers = (options.manufacturers ?? []).map((m) => m.name ?? "");
  const forms = options.dosageForms ?? [];
  const badge = scheduleBadge(item);

  // What a picked reference product filled in; its id tells the API the composition can be read into salts.
  const [reference, setReference] = useState<{ id: string; name: string; filled: Partial<Record<EditFillField, string>> } | null>(null);
  const [quick, setQuick] = useState<{ kind: QuickKind; field: GroupField } | null>(null);
  const { setValue } = form;
  const applyReference = (p: MedicineReferenceProduct) => {
    const filled = blanksFrom(referenceToForm(p, { categories: options.categories, therapeuticClasses: options.therapeuticClasses, units: options.units }), form.getValues());
    if (p.name) setValue("name", p.name.trim(), { shouldDirty: true, shouldValidate: true });
    setReference({ id: p.productId ?? "", name: p.name ?? "", filled });
  };
  // After the render that adds new names to the dropdowns: a dropdown can only show a choice it already has.
  useEffect(() => {
    for (const [field, value] of Object.entries(reference?.filled ?? {}) as [EditFillField, string][]) setValue(field, value, { shouldDirty: true, shouldValidate: true });
  }, [reference, setValue]);

  /** The active list, plus the medicine's own choice when it was made inactive since, plus new names. */
  const groupOptions = (field: GroupField, list: { value: string; label: string }[], own: { id?: string; name?: string } | undefined, noun: string) => {
    const kept = own?.id && !list.some((o) => o.value === own.id) ? [{ value: own.id, label: own.name ?? "" }] : [];
    return withNew([...choose([...list, ...kept], "None"), ...newMasterOptions(reference?.filled[field], form.watch(field))], noun);
  };
  const groupHint = (field: GroupField) => {
    const name = newMasterName(form.watch(field));
    return name ? `Will be created: ${name}` : undefined;
  };
  const groupSelect = (field: GroupField, kind: QuickKind, list: { value: string; label: string }[]) => (
    <Controller control={form.control} name={field} render={({ field: f }) => <Select ref={f.ref} value={f.value || NOTHING} onValueChange={(v) => (v === ADD_NEW ? setQuick({ kind, field }) : f.onChange(v === NOTHING ? "" : v))} options={list} />} />
  );

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const updated = await save.mutateAsync({ id: item.id ?? "", body: { ...formToItemRequest(v), referenceId: reference?.id || undefined }, version: item.version ?? 0 });
      onSaved(updated.version ?? 0);
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setConflict(true);
        return;
      }
      setFormError(applyApiError(e, form.setError, { CATALOG_ITEM_CODE_TAKEN: "code", CATALOG_SCHEDULE_UNKNOWN: "schedule", CATALOG_PACK_QUANTITY_INVALID: "packQuantity",
        CATALOG_CATEGORY_NOT_FOUND: "categoryId", CATALOG_CATEGORY_INACTIVE: "categoryId", CATALOG_CLASS_NOT_FOUND: "therapeuticClassId", CATALOG_CLASS_INACTIVE: "therapeuticClassId",
        CATALOG_UNIT_NOT_FOUND: "packUnitId", CATALOG_UNIT_INACTIVE: "packUnitId", CATALOG_UNIT_NAME_INVALID: "packUnitId", CATALOG_UNIT_CODE_TAKEN: "packUnitId", CATALOG_ITEM_UNIT_FIXED: "packUnitId" }));
    }
  });

  const leave = () => (isDirty ? setLeaving(true) : router.push(LIST));

  // Ctrl+S saves from any field; Esc leaves (asks first when something changed). A browser close asks too.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s" && !e.defaultPrevented) {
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

  return (
    <form ref={formRef} onSubmit={onSubmit} noValidate className="flex flex-col gap-6" data-testid="item-form">
      <div className="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-3">
        <Badge tint={badge.tint}>{badge.label}</Badge>
        {!item.active && <Badge tint="slate">Inactive</Badge>}
        {item.source === "DRUGDB" && <span>Filled from DrugDB; your changes here are kept.</span>}
        <span>Every change is recorded in the audit report.</span>
      </div>

      {conflict && (
        <Callout
          tone="warning"
          action={
            <Button variant="outline" size="sm" onClick={onReload}>
              Reload
            </Button>
          }
        >
          Someone else changed this medicine while you were editing. Reload to see their version; your unsaved changes will be lost.
        </Callout>
      )}
      {formError && <Callout tone="critical">{formError}</Callout>}
      {saved && !isDirty && <Callout tone="success">Saved.</Callout>}

      <FieldGroup title="Details">
        <div className="grid gap-4 md:grid-cols-2">
          <Field label="Medicine name" error={errors.name?.message} hint="Change the name to search the medicine reference. Picking a match fills only the empty fields." required className="md:col-span-2">
            <Controller control={form.control} name="name" render={({ field }) => <MedicineReferenceSearch saved value={field.value} onChange={field.onChange} onBlur={field.onBlur} onPick={applyReference} />} />
          </Field>
          {reference && (
            <Callout tone="info" className="md:col-span-2" data-testid="reference-picked">
              {Object.keys(reference.filled).length > 0 ? <>The empty fields were filled from <span className="font-medium">{reference.name}</span>. Check them before you save; masters that are new are added too.</> : <>Every field <span className="font-medium">{reference.name}</span> could fill already has a value, so only the name was changed.</>}
            </Callout>
          )}
          <Field label="Print name" error={errors.printName?.message} hint="Shorter name for bills. Leave blank to print the medicine name." optional>
            <Input autoComplete="off" {...form.register("printName")} />
          </Field>
          <Field label="Marketed by" error={errors.marketedBy?.message} hint="The company that sells it, if that is not the manufacturer. A new one is added when you save." optional>
            <Input autoComplete="off" {...form.register("marketedBy")} />
          </Field>
          <Field label="Code" error={errors.code?.message} hint="Your own short code. Letters, digits, / _ or -." optional>
            <Input autoComplete="off" className="font-mono" {...form.register("code")} />
          </Field>
          <Field label="Brand" error={errors.brand?.message} hint="A new brand is added to your brands when you save." optional>
            <Input autoComplete="off" {...form.register("brand")} />
          </Field>
          <Field label="Generic name" error={errors.genericName?.message} optional>
            <Input autoComplete="off" {...form.register("genericName")} />
          </Field>
          <Field label="Manufacturer" error={errors.manufacturerName?.message} hint="Pick one or type a new name to add it." optional className="md:col-span-2">
            <Controller control={form.control} name="manufacturerName" render={({ field }) => <SuggestInput ref={field.ref} name={field.name} value={field.value} onChange={field.onChange} onBlur={field.onBlur} suggestions={makers} autoComplete="off" />} />
          </Field>
        </div>
      </FieldGroup>

      <FieldGroup title="Classification">
        <div className="grid gap-4 md:grid-cols-2">
          <Field label="Category" error={errors.categoryId?.message} hint={groupHint("categoryId")} optional>
            {groupSelect("categoryId", "category", groupOptions("categoryId", groupChoices(options.categories), item.category, "category"))}
          </Field>
          <Field label="Therapeutic class" error={errors.therapeuticClassId?.message} hint={groupHint("therapeuticClassId")} optional>
            {groupSelect("therapeuticClassId", "therapeuticClass", groupOptions("therapeuticClassId", groupChoices(options.therapeuticClasses), item.therapeuticClass, "therapeutic class"))}
          </Field>
          {item.packUnit ? (
            <Field label="Pack unit" hint="Stock and purchases count in this unit, so it can't be changed.">
              <Input value={`${item.packUnit.name} (${item.packUnit.code})`} disabled readOnly />
            </Field>
          ) : (
            <Field label="Pack unit" error={errors.packUnitId?.message} hint={groupHint("packUnitId") ?? "Stock and purchases count in this unit. Once saved it can't be changed."} optional>
              {groupSelect("packUnitId", "unit", groupOptions("packUnitId", unitChoices(options.units), undefined, "unit"))}
            </Field>
          )}
        </div>
      </FieldGroup>

      <FieldGroup title="Pharmacy" description="Composition, form, pack and schedule. A pharmacist should confirm the schedule before the medicine is sold.">
        <div className="grid gap-4 md:grid-cols-2">
          <Field label="Composition" error={errors.composition?.message} hint="Salts and strength, for example Paracetamol (650mg)." optional className="md:col-span-2">
            <Textarea rows={2} {...form.register("composition")} />
          </Field>
          <Field label="Dosage form" error={errors.dosageForm?.message} optional>
            <Controller control={form.control} name="dosageForm" render={({ field }) => <SuggestInput ref={field.ref} name={field.name} value={field.value} onChange={field.onChange} onBlur={field.onBlur} suggestions={forms} autoComplete="off" />} />
          </Field>
          <Field label="Pack type" error={errors.packType?.message} hint="Strip, bottle, tube…" optional>
            <Input autoComplete="off" {...form.register("packType")} />
          </Field>
          <Field label="Units in a pack" error={errors.packQuantity?.message} optional>
            <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register("packQuantity")} />
          </Field>
          <Field label="Pack label" error={errors.packLabel?.message} hint="As printed, for example strip of 15 tablets." optional>
            <Input autoComplete="off" {...form.register("packLabel")} />
          </Field>
          <Field label="Schedule" error={errors.schedule?.message}>
            <Controller
              control={form.control}
              name="schedule"
              render={({ field }) => <Select ref={field.ref} value={field.value || NO_SCHEDULE} onValueChange={(v) => field.onChange(v === NO_SCHEDULE ? "" : v)} options={schedules} />}
            />
          </Field>
          <Field label="Prescription required" error={errors.rxRequired?.message}>
            <Controller control={form.control} name="rxRequired" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={RX_OPTIONS} />} />
          </Field>
        </div>
      </FieldGroup>

      <FieldGroup title="Tax">
        <div className="grid gap-4 md:grid-cols-2">
          <Field label="HSN code" error={errors.hsnCode?.message} hint="Pick from the list or type 4, 6 or 8 digits." optional>
            <HsnFetch hsn={form.watch("hsnCode") ?? ""}>
              <Controller control={form.control} name="hsnCode" render={({ field }) => <HsnCodeInput ref={field.ref} name={field.name} value={field.value} onChange={field.onChange} onBlur={field.onBlur} />} />
            </HsnFetch>
          </Field>
        </div>
      </FieldGroup>

      <FieldGroup title="Status">
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" {...form.register("active")} />
          <span>
            <span className="block">Active</span>
            <span className="block text-[12.5px] text-ink-3">Inactive medicines stay in old bills and reports but aren&rsquo;t offered for new ones.</span>
          </span>
        </label>
      </FieldGroup>

      <div className="sticky bottom-0 -mx-4 flex flex-wrap items-center justify-end gap-2 border-t border-line bg-paper px-4 py-3">
        {leaving ? (
          <>
            <p className="mr-auto text-[13px] text-ink-2">You have unsaved changes. Leave without saving?</p>
            <Button variant="ghost" onClick={() => setLeaving(false)}>
              Keep editing
            </Button>
            <Button variant="outline" onClick={() => router.push(LIST)} data-testid="item-discard">
              Discard changes
            </Button>
          </>
        ) : (
          <>
            <Button variant="ghost" onClick={leave}>
              Cancel <Kbd className="ml-1 hidden sm:inline-flex">Esc</Kbd>
            </Button>
            <Button type="submit" loading={isSubmitting} disabled={!isDirty || conflict} title={keyText("Save · Ctrl+S")} data-testid="item-save">
              <Icon name="check" />
              Save changes
            </Button>
          </>
        )}
      </div>
      {quick && (
        <QuickCreateDialog
          kind={quick.kind}
          onClose={() => setQuick(null)}
          // One tick later, so the dropdown has the new option mounted before it is asked to show it.
          onCreated={(id) => setTimeout(() => setValue(quick.field, id, { shouldDirty: true, shouldValidate: true }), 0)}
        />
      )}
    </form>
  );
}
