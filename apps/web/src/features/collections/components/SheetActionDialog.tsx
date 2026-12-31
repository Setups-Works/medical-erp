"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { CollectionSheetDetail } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Textarea } from "@marunthagam/ui";
import { COLLECTION_ENTRY_NOTE_DEFAULT_MAX, COLLECTION_REASON_DEFAULT_MAX, COLLECTION_REFERENCE_DEFAULT_MAX, cancelCollectionSheetFormFor, collectionEntryFormFor } from "@marunthagam/validation";
import { useAddCollectionBills, useAddCollectionEntry, useCancelCollectionSheet, useCloseCollectionSheet, useCollectionOptions } from "../queries";
import { collectionError, isStale } from "../utils";
import { BillPicker, type PickedBill } from "./BillPicker";

export type SheetAction = { kind: "entry"; lineId: string } | { kind: "bills" } | { kind: "close" } | { kind: "cancel" };

const FIELD: Record<string, string> = { PAYMENT_COLLECTION_AMOUNT_INVALID: "amount", PAYMENT_COLLECTION_AMOUNT_EXCEEDS: "amount", PAYMENT_COLLECTION_DATE_INVALID: "collectedOn", PAYMENT_COLLECTION_REFERENCE_INVALID: "reference", PAYMENT_COLLECTION_NOTE_INVALID: "note", PAYMENT_COLLECTION_REASON_INVALID: "reason" };

/** Note a collection, tag more bills, close or cancel: one dialog, one small form per kind. Sends the version the person saw. */
export function SheetActionDialog({ sheet, action, onClose, onDone }: { sheet: CollectionSheetDetail; action: SheetAction | null; onClose: () => void; onDone: (message: string) => void }) {
  return (
    <Dialog open={action !== null} onOpenChange={(o) => !o && onClose()}>
      {action && <Body key={action.kind} sheet={sheet} action={action} onClose={onClose} onDone={onDone} />}
    </Dialog>
  );
}

type Values = { amount: string; collectedOn: string; reference: string; note: string; reason: string };

function Body({ sheet, action, onClose, onDone }: { sheet: CollectionSheetDetail; action: SheetAction; onClose: () => void; onDone: (message: string) => void }) {
  const options = useCollectionOptions();
  const addEntry = useAddCollectionEntry();
  const addBills = useAddCollectionBills();
  const close = useCloseCollectionSheet();
  const cancel = useCancelCollectionSheet();
  const [picked, setPicked] = useState<PickedBill[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const line = action.kind === "entry" ? (sheet.lines ?? []).find((l) => l.id === action.lineId) : undefined;
  const reasonMax = options.data?.reasonMaxLength ?? COLLECTION_REASON_DEFAULT_MAX;
  const today = options.data?.today ?? "";
  const schema = useMemo(
    () =>
      action.kind === "cancel"
        ? cancelCollectionSheetFormFor(reasonMax)
        : collectionEntryFormFor({ remaining: line?.remaining, sheetDate: sheet.sheetDate, today: today || undefined, referenceMaxLength: options.data?.referenceMaxLength, entryNoteMaxLength: options.data?.entryNoteMaxLength }),
    [action.kind, reasonMax, line?.remaining, sheet.sheetDate, today, options.data?.referenceMaxLength, options.data?.entryNoteMaxLength],
  );
  const form = useForm<Values>({ // Closing and tagging bills have no fields of their own: nothing to validate there.
    resolver: action.kind === "entry" || action.kind === "cancel" ? (zodResolver(schema as never) as never) : undefined, defaultValues: { amount: "", collectedOn: today, reference: "", note: "", reason: "" } });
  const { errors, isSubmitting } = form.formState;
  const base = { id: sheet.id ?? "", version: sheet.version ?? 0 };
  const taken = new Set((sheet.lines ?? []).map((l) => l.invoiceId ?? ""));

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      if (action.kind === "entry") {
        await addEntry.mutateAsync({ ...base, body: { lineId: action.lineId, amount: v.amount.trim(), collectedOn: v.collectedOn, reference: v.reference.trim() || undefined, note: v.note.trim() || undefined } });
        onDone(`Collection noted against ${line?.invoiceNo ?? "the bill"}.`);
      } else if (action.kind === "bills") {
        if (picked.length === 0) return setError("Tag at least one bill.");
        await addBills.mutateAsync({ ...base, invoices: picked.map((p) => ({ customerId: p.customerId, invoiceId: p.invoiceId })) });
        onDone(`${picked.length} ${picked.length === 1 ? "bill" : "bills"} tagged to ${sheet.docNo}.`);
      } else if (action.kind === "close") {
        await close.mutateAsync(base);
        onDone(`Sheet ${sheet.docNo} closed.`);
      } else {
        await cancel.mutateAsync({ ...base, reason: v.reason.trim() });
        onDone(`Sheet ${sheet.docNo} cancelled.`);
      }
    } catch (e) {
      const field = FIELD[(e as { code?: string }).code ?? ""];
      if (field) return form.setError(field as keyof Values, { type: "server", message: collectionError(e, "Check this field.") });
      setStale(isStale(e));
      setError(collectionError(e, "Couldn't save the change. Try again."));
    }
  });

  const copy = {
    entry: { title: `Note a collection · ${line?.invoiceNo ?? ""}`, description: `${line?.customerName ?? ""}. What the collector brought back for this bill. It does not change what the customer owes: record the receipt for that.`, submit: "Note collection" },
    bills: { title: `Tag more bills to ${sheet.docNo}`, description: "Find a customer and tick the open bills to add.", submit: "Tag bills" },
    close: { title: `Close ${sheet.docNo}?`, description: "The round is over. The bills become free to tag to another sheet and this sheet can't be changed any more.", submit: "Close sheet" },
    cancel: { title: `Cancel ${sheet.docNo}?`, description: "Only a sheet with no collections noted can be cancelled. Its bills become free again. This is kept in the audit trail.", submit: "Cancel sheet" },
  }[action.kind];

  return (
    <DialogContent
      title={copy.title}
      description={copy.description}
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="col-action-reload">Close and reload the sheet</Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>{action.kind === "cancel" ? "Keep the sheet" : "Not now"}</Button>
            <Button type="submit" form="col-action-form" variant={action.kind === "cancel" ? "destructive" : "default"} loading={isSubmitting} data-testid="col-action-submit">{copy.submit}</Button>
          </>
        )
      }
    >
      <form id="col-action-form" onSubmit={(e) => void submit(e)} noValidate className="flex flex-col gap-3" data-testid={`col-${action.kind}-form`}>
        {error && <Callout tone="critical">{error}</Callout>}
        {action.kind === "entry" && (
          <>
            <p className="text-[13px] text-ink-2">Still to collect on this bill: <strong data-testid="col-entry-remaining">{line?.remaining}</strong></p>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Amount collected" error={errors.amount?.message} required>
                <Input inputMode="decimal" autoComplete="off" autoFocus {...form.register("amount")} data-testid="col-amount" />
              </Field>
              <Field label="Collected on" error={errors.collectedOn?.message} required>
                <Controller control={form.control} name="collectedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={sheet.sheetDate} max={today || undefined} placeholder="Pick a date" />} />
              </Field>
            </div>
            <Field label="Reference" error={errors.reference?.message} hint="Cheque, UPI or receipt number" optional>
              <Input autoComplete="off" maxLength={options.data?.referenceMaxLength ?? COLLECTION_REFERENCE_DEFAULT_MAX} {...form.register("reference")} data-testid="col-reference" />
            </Field>
            <Field label="Note" error={errors.note?.message} optional>
              <Input autoComplete="off" maxLength={options.data?.entryNoteMaxLength ?? COLLECTION_ENTRY_NOTE_DEFAULT_MAX} {...form.register("note")} data-testid="col-entry-note" />
            </Field>
          </>
        )}
        {action.kind === "bills" && <BillPicker picked={picked} onToggle={(b) => setPicked((cur) => (cur.some((p) => p.invoiceId === b.invoiceId) ? cur.filter((p) => p.invoiceId !== b.invoiceId) : [...cur, b]))} exclude={taken} max={Math.max(0, (options.data?.maxLines ?? 50) - taken.size)} />}
        {action.kind === "cancel" && (
          <Field label="Reason" error={errors.reason?.message} hint={`${form.watch("reason").length} / ${reasonMax}`} required>
            <Textarea rows={3} autoFocus maxLength={reasonMax + 50} {...form.register("reason")} data-testid="col-cancel-reason" />
          </Field>
        )}
      </form>
    </DialogContent>
  );
}
