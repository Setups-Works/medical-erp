import { zodResolver } from "@hookform/resolvers/zod";
import type { ItemAddOptions, MedicineReferenceProduct } from "@marunthagam/api-client";
import { isApiError } from "@marunthagam/api-client";
import { mrpHint } from "@marunthagam/ui/format";
import { emptyAddForm, formToCreateRequest, HSN_PATTERN, type ItemAddForm, itemAddForm, newMasterName, REFERENCE_FIELDS, type ReferenceField, referenceToForm, RX_CHOICES } from "@marunthagam/validation";
import { useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import { applyApiError, problemMessage } from "@/api/problem";
import { ScanSheet } from "@/devices/ScanSheet";
import { useHsnCodes } from "@/features/medicines/queries";
import { ReferenceName } from "@/features/medicines/ReferenceName";
import { useDocumentId } from "@/offline/id";
import { Button, Callout, Sheet, Skeleton } from "@/ui";
import { ChoiceField, TextField } from "./fields";
import { useAddMedicine, useAddOptions, useHsnTax } from "./queries";

const TITLE = "Add a medicine";
const RX: Record<(typeof RX_CHOICES)[number], string> = { UNSET: "Not set yet", YES: "Yes", NO: "No" };
/** What the reference fills that this short form has no field for. */
const UNSEEN = [["categoryId", "category"], ["therapeuticClassId", "class"], ["packUnitId", "pack unit"]] as const;
type Reference = { id: string; name: string; mrp: string | null; filled: Partial<Record<ReferenceField, string>> };
const CODE_FIELDS = { CATALOG_SCHEDULE_UNKNOWN: "schedule", CATALOG_PACK_QUANTITY_INVALID: "packQuantity" } as const;

/** The short form of the web's Add medicine. It stays open, because the next medicine usually follows. */
export function MedicineSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const options = useAddOptions();
  if (open && options.data) return <Form options={options.data} onClose={onClose} />;
  return (
    <Sheet open={open} onClose={onClose} title={TITLE}>
      {options.isError ? (
        <>
          <Callout tone="critical">{problemMessage(options.error, "Couldn't load the lists for this form.")}</Callout>
          <Button variant="outline" title="Try again" loading={options.isFetching} onPress={() => void options.refetch()} />
        </>
      ) : (
        <Skeleton height={160} />
      )}
    </Sheet>
  );
}

function Form({ options, onClose }: { options: ItemAddOptions; onClose: () => void }) {
  const add = useAddMedicine();
  const { id, renew } = useDocumentId();
  const [problem, setProblem] = useState<string | null>(null);
  const [added, setAdded] = useState("");
  const [scanning, setScanning] = useState(false);
  const [reference, setReference] = useState<Reference | null>(null);
  const { control, handleSubmit, setError, setValue, getValues, reset } = useForm<ItemAddForm>({ resolver: zodResolver(itemAddForm), defaultValues: emptyAddForm });
  const [hsn, maker, barcodes] = useWatch({ control, name: ["hsnCode", "manufacturerName", "barcodes"] });
  const tax = useHsnTax(hsn.trim(), !!hsn.trim() && HSN_PATTERN.test(hsn.trim()));
  const hsnCodes = useHsnCodes().data?.items ?? [];
  const aboutHsn = (code: string) => {
    const c = hsnCodes.find((x) => x.code === code);
    return c && [c.description, c.rate && `GST ${c.rate}%`].filter(Boolean).join(" · ");
  };
  /** Another pick replaces what the one before filled; what the person typed over it stays. */
  const fillFrom = (p: MedicineReferenceProduct) => {
    const filled = referenceToForm(p, { categories: options.categories, therapeuticClasses: options.therapeuticClasses, units: options.units });
    for (const field of REFERENCE_FIELDS) {
      const value = filled[field] ?? (reference?.filled[field] === getValues(field) ? "" : undefined);
      if (value !== undefined) setValue(field, value, { shouldDirty: true, shouldValidate: true });
    }
    setReference({ id: p.productId ?? "", name: p.name ?? "", mrp: mrpHint(p.mrp), filled });
    setAdded("");
    setProblem(null);
  };
  const nameOf = (value: string) => newMasterName(value) ?? [...(options.categories ?? []), ...(options.therapeuticClasses ?? []), ...(options.units ?? [])].find((x) => x.id === value)?.name;
  const unseen = UNSEEN.flatMap(([field, word]) => (reference?.filled[field] ? [`${word} ${nameOf(reference.filled[field]) ?? ""}`] : []));
  const makers = (options.manufacturers ?? []).map((m) => m.name ?? "").filter(Boolean);
  const newMaker = !!maker.trim() && !makers.some((m) => m.toLowerCase() === maker.trim().toLowerCase());
  const submit = handleSubmit(async (values) => {
    setProblem(null);
    setAdded("");
    try {
      const made = await add.mutateAsync({ body: { ...formToCreateRequest(values), referenceId: reference?.id || undefined }, id });
      setAdded(made.item?.name ?? values.name);
      renew();
      setReference(null);
      reset(emptyAddForm);
    } catch (e) {
      setProblem(applyApiError(e, setError, CODE_FIELDS));
      if (isApiError(e) && e.status >= 400 && e.status < 500) renew();
    }
  });
  if (scanning) {
    return <ScanSheet open onClose={() => setScanning(false)} onCode={({ codes }) => setValue("barcodes", codes[0] ? [{ code: codes[0] }] : [])} />;
  }
  return (
    <Sheet open onClose={onClose} title={TITLE} footer={<Button size="lg" block title="Add medicine" loading={add.isPending} onPress={() => void submit()} />}>
      {added ? <Callout tone="success">{`${added} is added. Add the next one, or close this.`}</Callout> : null}
      {problem ? <Callout tone="critical">{problem}</Callout> : null}
      <Button variant="outline" icon="scan" title={barcodes[0] ? `Barcode ${barcodes[0].code}` : "Scan the barcode"} label={barcodes[0] ? `Barcode ${barcodes[0].code}. Scan another one` : undefined} onPress={() => setScanning(true)} />
      <Controller control={control} name="name" render={({ field, fieldState }) => <ReferenceName value={field.value} onChange={field.onChange} onBlur={field.onBlur} error={fieldState.error?.message} onPick={fillFrom} />} />
      {reference ? (
        <Callout tone="success" title={`Filled from the medicine reference: ${reference.name}`}>
          {["Check it against the pack.", unseen.length ? `Also filled: ${unseen.join(", ")}.` : "", reference.mrp ? `MRP ${reference.mrp} is only a hint; the real one comes with each batch.` : ""].filter(Boolean).join(" ")}
        </Callout>
      ) : null}
      <TextField control={control} name="composition" label="Composition" optional autoCorrect={false} />
      <TextField control={control} name="manufacturerName" label="Manufacturer" optional hint={newMaker ? "New: added with the medicine." : undefined} suggestions={makers} autoCapitalize="words" autoCorrect={false} />
      <TextField control={control} name="dosageForm" label="Dosage form" optional suggestions={options.dosageForms ?? []} autoCorrect={false} />
      <TextField control={control} name="packLabel" label="Pack" optional hint="As printed, for example strip of 10." autoCorrect={false} />
      <TextField control={control} name="packQuantity" label="Units in a pack" optional keyboardType="decimal-pad" />
      <TextField control={control} name="hsnCode" label="HSN code" optional maxLength={8} suggestions={hsnCodes.map((c) => c.code ?? "")} describe={aboutHsn} hint={tax.data?.mapped && tax.data.rate ? `GST ${tax.data.rate}%, from the HSN code.` : tax.data ? "No GST rate is known for this HSN code yet." : "GST comes from the HSN code."} />
      <ChoiceField control={control} name="schedule" label="Schedule" optional hint="From the pack." options={[{ value: "", label: "Not set yet" }, ...(options.schedules ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))]} placeholder="Choose the schedule" />
      <ChoiceField control={control} name="rxRequired" label="Needs a prescription" options={RX_CHOICES.map((value) => ({ value, label: RX[value] }))} placeholder="Choose one" />
    </Sheet>
  );
}
