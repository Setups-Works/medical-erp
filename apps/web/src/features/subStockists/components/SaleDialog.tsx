"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { SubStockist } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Select, isoDateInZone } from "@marunthagam/ui";
import { subStockistSaleForm, SUB_BATCH_MAX, SUB_REFERENCE_MAX, SUB_SOLD_TO_MAX, type SubStockistSaleValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useRecordSale, useSubStock } from "../queries";

const FIELD_FOR_CODE = { SUBSTOCKIST_DATE_INVALID: "docDate", SUBSTOCKIST_SOLD_TO_INVALID: "soldTo" } as const;
const EMPTY_LINE = { itemId: "", batchNo: "", qty: "", freeQty: "", rate: "" };

/** A sale the sub-stockist reports. Only medicines they still hold can be chosen. */
export function SaleDialog({ subStockist, onClose }: { subStockist: SubStockist; onClose: () => void }) {
  const id = subStockist.id ?? "";
  const stock = useSubStock(id);
  const record = useRecordSale(id);
  const [idempotencyKey] = useState(() => crypto.randomUUID());
  const [error, setError] = useState<string | null>(null);
  const form = useForm<SubStockistSaleValues>({
    resolver: zodResolver(subStockistSaleForm),
    defaultValues: { docDate: isoDateInZone("Asia/Kolkata"), soldTo: "", reference: "", notes: "", lines: [EMPTY_LINE] },
  });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const errors = form.formState.errors;
  const items = (stock.data ?? []).filter((h) => Number(h.held) > 0).map((h) => ({ value: h.itemId ?? "", label: `${h.itemName} (holds ${h.held})` }));

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await record.mutateAsync({ body: v, idempotencyKey });
      toast.success("Sale recorded.");
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  return (
    <Dialog open onOpenChange={(o) => !o && !record.isPending && onClose()}>
      <DialogContent
        title="Record a sale"
        description="What they sold onwards. None of our stock or money moves."
        footer={
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={record.isPending}>
              Cancel
            </Button>
            <Button type="submit" form="substockist-sale-form" loading={record.isPending} data-testid="substockist-sale-save">
              Record sale
            </Button>
          </>
        }
      >
        <form id="substockist-sale-form" noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
          {error && <Callout tone="critical">{error}</Callout>}
          {stock.isError && <Callout tone="critical">{problemMessage(stock.error, "Couldn't load what they hold.")}</Callout>}
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Date" error={errors.docDate?.message} required>
              <Controller control={form.control} name="docDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={subStockist.startDate} placeholder="Pick a date" />} />
            </Field>
            <Field label="Sold to" error={errors.soldTo?.message} required>
              <Input maxLength={SUB_SOLD_TO_MAX} {...form.register("soldTo")} data-testid="substockist-sold-to" />
            </Field>
          </div>
          <Field label="Their bill number" error={errors.reference?.message} optional>
            <Input maxLength={SUB_REFERENCE_MAX} {...form.register("reference")} />
          </Field>
          {lines.fields.map((line, i) => (
            <fieldset key={line.id} className="flex flex-col gap-3 border-t border-line pt-3">
              <legend className="sr-only">Medicine {i + 1}</legend>
              <Field label="Medicine" error={errors.lines?.[i]?.itemId?.message} required>
                <Controller control={form.control} name={`lines.${i}.itemId`} render={({ field }) => <Select value={field.value || undefined} onValueChange={field.onChange} options={items} placeholder="Choose a medicine" />} />
              </Field>
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
                <Field label="Quantity" error={errors.lines?.[i]?.qty?.message} required>
                  <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register(`lines.${i}.qty`)} data-testid={`substockist-qty-${i}`} />
                </Field>
                <Field label="Free" error={errors.lines?.[i]?.freeQty?.message}>
                  <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register(`lines.${i}.freeQty`)} />
                </Field>
                <Field label="Rate (₹)" error={errors.lines?.[i]?.rate?.message} required>
                  <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register(`lines.${i}.rate`)} data-testid={`substockist-rate-${i}`} />
                </Field>
                <Field label="Batch" error={errors.lines?.[i]?.batchNo?.message}>
                  <Input maxLength={SUB_BATCH_MAX} {...form.register(`lines.${i}.batchNo`)} />
                </Field>
              </div>
              {lines.fields.length > 1 && (
                <Button type="button" variant="ghost" size="sm" className="self-start" onClick={() => lines.remove(i)}>
                  Remove medicine
                </Button>
              )}
            </fieldset>
          ))}
          <Button type="button" variant="outline" size="sm" className="self-start" onClick={() => lines.append(EMPTY_LINE)}>
            Add medicine
          </Button>
        </form>
      </DialogContent>
    </Dialog>
  );
}
