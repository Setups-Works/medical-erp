"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { d, fixed } from "@marunthagam/billing-engine";
import { Button, Callout, Dialog, DialogContent, Field, Select, Textarea, formatMoney } from "@marunthagam/ui";
import { COLLECTION_NOTES_DEFAULT_MAX, newCollectionSheetFormFor, type NewCollectionSheetForm } from "@marunthagam/validation";
import { SetupFix } from "@/components/SetupFix";
import { useCollectionOptions, useCreateCollectionSheet } from "../queries";
import { collectionError, isSeriesMissing } from "../utils";
import { BillPicker, type PickedBill } from "./BillPicker";

/**
 * Tag bills to a salesman or collector on a new numbered sheet. Pick who collects, find customers and tick their open
 * bills (from any number of customers), then create. The open amount of each bill is read by the server at that moment.
 */
export function NewSheetDialog({ open, onClose, onCreated }: { open: boolean; onClose: () => void; onCreated: (id: string, docNo: string) => void }) {
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      {open && <Form onClose={onClose} onCreated={onCreated} />}
    </Dialog>
  );
}

function Form({ onClose, onCreated }: { onClose: () => void; onCreated: (id: string, docNo: string) => void }) {
  const options = useCollectionOptions();
  const create = useCreateCollectionSheet();
  const [picked, setPicked] = useState<PickedBill[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [seriesMissing, setSeriesMissing] = useState(false);
  const [key] = useState(() => crypto.randomUUID());
  const notesMax = options.data?.notesMaxLength ?? COLLECTION_NOTES_DEFAULT_MAX;
  const schema = useMemo(() => newCollectionSheetFormFor({ notesMaxLength: notesMax }), [notesMax]);
  const form = useForm<NewCollectionSheetForm>({ resolver: zodResolver(schema), defaultValues: { salesmanId: "", branchId: "", notes: "" } });
  const { errors, isSubmitting } = form.formState;
  const branches = options.data?.branches ?? [];
  const salesmen = options.data?.salesmen ?? [];
  const total = picked.reduce((sum, p) => sum.plus(d(p.open)), d(0));

  const toggle = (bill: PickedBill) => setPicked((cur) => (cur.some((p) => p.invoiceId === bill.invoiceId) ? cur.filter((p) => p.invoiceId !== bill.invoiceId) : [...cur, bill]));

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    setSeriesMissing(false);
    if (picked.length === 0) return setError("Tag at least one bill.");
    try {
      const sheet = await create.mutateAsync({
        idempotencyKey: key,
        body: { salesmanId: v.salesmanId, branchId: v.branchId || undefined, notes: v.notes.trim() || undefined, invoices: picked.map((p) => ({ customerId: p.customerId, invoiceId: p.invoiceId })) },
      });
      onCreated(sheet.id ?? "", sheet.docNo ?? "");
    } catch (e) {
      setSeriesMissing(isSeriesMissing(e));
      setError(collectionError(e, "Couldn't create the collection sheet."));
    }
  });

  return (
    <DialogContent
      title="New collection sheet"
      description="Hand a set of unpaid bills to a salesman or collector and note what comes back."
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>Not now</Button>
          <Button type="submit" form="col-new-form" loading={isSubmitting} data-testid="col-create">Create sheet</Button>
        </>
      }
    >
      <form id="col-new-form" onSubmit={(e) => void submit(e)} noValidate className="flex flex-col gap-4" data-testid="col-new-form">
        {error && (
          <Callout tone="critical" action={seriesMissing && <SetupFix need="numbering" branchId={form.getValues("branchId")} onAdded={() => { setError(null); setSeriesMissing(false); }} />}>
            {error}
          </Callout>
        )}
        {options.isError && <Callout tone="critical">Couldn&rsquo;t load the salesmen and branches. Close this and try again.</Callout>}
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Collector" error={errors.salesmanId?.message} required>
            <Controller control={form.control} name="salesmanId" render={({ field }) => (
              <Select value={field.value} onValueChange={field.onChange} placeholder={salesmen.length ? "Choose" : "No active salesman"} options={salesmen.map((s) => ({ value: s.id ?? "", label: s.code ? `${s.name} (${s.code})` : (s.name ?? "") }))} data-testid="col-salesman" />
            )} />
          </Field>
          {branches.length > 1 && (
            <Field label="Branch" error={errors.branchId?.message} optional>
              <Controller control={form.control} name="branchId" render={({ field }) => (
                <Select value={field.value} onValueChange={field.onChange} placeholder="This branch" options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />
              )} />
            </Field>
          )}
        </div>
        <Field label="Notes" error={errors.notes?.message} hint={`${form.watch("notes").length} / ${notesMax}`} optional>
          <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="col-notes" />
        </Field>
        <BillPicker picked={picked} onToggle={toggle} exclude={new Set()} max={options.data?.maxLines ?? 50} />
        <p className="text-[13px] text-ink-2" data-testid="col-picked">
          {picked.length === 0 ? "No bills tagged yet." : `${picked.length} ${picked.length === 1 ? "bill" : "bills"} tagged · ${formatMoney(fixed(total, 4))} to collect`}
        </p>
      </form>
    </DialogContent>
  );
}
