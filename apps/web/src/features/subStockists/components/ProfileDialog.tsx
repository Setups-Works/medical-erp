"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { SubStockist } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Dialog, DialogContent, Field, Input, Textarea, isoDateInZone } from "@marunthagam/ui";
import { subStockistForm, SUB_NOTES_MAX, SUB_TERRITORY_MAX, type SubStockistValues } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCreateSubStockist, useUpdateSubStockist } from "../queries";

const FIELD_FOR_CODE = {
  SUBSTOCKIST_CUSTOMER_INVALID: "customerId",
  SUBSTOCKIST_DUPLICATE: "customerId",
  SUBSTOCKIST_START_INVALID: "startDate",
  SUBSTOCKIST_COMMISSION_INVALID: "commissionPercent",
} as const;

type Props = { subStockist: SubStockist | null; onClose: () => void; onSaved: (saved: SubStockist) => void };

/** Make a retailer a sub-stockist, or change the arrangement. Who it is about can't change. */
export function ProfileDialog({ subStockist, onClose, onSaved }: Props) {
  const create = useCreateSubStockist();
  const update = useUpdateSubStockist();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<SubStockistValues>({
    resolver: zodResolver(subStockistForm),
    defaultValues: {
      customerId: subStockist?.customerId ?? "",
      startDate: subStockist?.startDate ?? isoDateInZone("Asia/Kolkata"),
      commissionPercent: subStockist?.commissionPercent ?? "",
      territory: subStockist?.territory ?? "",
      notes: subStockist?.notes ?? "",
      active: subStockist?.active ?? true,
    },
  });
  const errors = form.formState.errors;
  const busy = create.isPending || update.isPending;

  const submit = form.handleSubmit(async ({ customerId, active, ...terms }) => {
    setError(null);
    try {
      const saved = subStockist?.id
        ? await update.mutateAsync({ id: subStockist.id, version: subStockist.version ?? 0, body: { ...terms, active } })
        : await create.mutateAsync({ customerId, ...terms });
      toast.success("Sub-stockist saved.");
      onSaved(saved as SubStockist);
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  return (
    <Dialog open onOpenChange={(o) => !o && !busy && onClose()}>
      <DialogContent
        title={subStockist ? "Change arrangement" : "Add sub-stockist"}
        description="Wholesale bills from the start date count as stock sent to them."
        footer={
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={busy}>
              Cancel
            </Button>
            <Button type="submit" form="substockist-form" loading={busy} data-testid="substockist-save">
              Save
            </Button>
          </>
        }
      >
        <form id="substockist-form" noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
          {error && <Callout tone="critical">{error}</Callout>}
          {!subStockist && <RetailerPicker error={errors.customerId?.message} onPick={(id) => form.setValue("customerId", id, { shouldValidate: Boolean(id) })} />}
          <Field label="Start date" error={errors.startDate?.message} required>
            <Controller control={form.control} name="startDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
          </Field>
          <Field label="Commission on their sales (%)" error={errors.commissionPercent?.message} optional>
            <Input inputMode="decimal" autoComplete="off" maxLength={6} className="font-mono" {...form.register("commissionPercent")} data-testid="substockist-commission" />
          </Field>
          <Field label="Territory" error={errors.territory?.message} optional>
            <Input maxLength={SUB_TERRITORY_MAX} {...form.register("territory")} />
          </Field>
          <Field label="Notes" error={errors.notes?.message} optional>
            <Textarea rows={2} maxLength={SUB_NOTES_MAX} {...form.register("notes")} />
          </Field>
          {subStockist && (
            <label className="flex items-center gap-2 text-[13.5px] text-ink">
              <Controller control={form.control} name="active" render={({ field }) => <Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)} />} />
              Active
            </label>
          )}
        </form>
      </DialogContent>
    </Dialog>
  );
}

function RetailerPicker({ error, onPick }: { error?: string; onPick: (id: string) => void }) {
  const [picked, setPicked] = useState<string | null>(null);
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useCustomers({ q, type: "RETAILER", active: true }, 0);
  if (picked !== null)
    return (
      <div className="flex flex-wrap items-center gap-2 text-[13.5px]">
        <span className="text-ink-3">Retailer</span>
        <span className="font-medium text-ink">{picked}</span>
        <Button
          type="button"
          variant="ghost"
          size="sm"
          onClick={() => {
            setPicked(null);
            onPick("");
          }}
        >
          Change
        </Button>
      </div>
    );
  return (
    <SearchPicker
      label="Retailer"
      placeholder="Search by name"
      testId="substockist-retailer"
      text={text}
      onTextChange={setText}
      hits={hits.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "" }))}
      searching={hits.isFetching}
      active={Boolean(q)}
      error={hits.isError ? problemMessage(hits.error, "Couldn't search the retailers.") : null}
      emptyText="No active retailer matches."
      fieldError={error}
      required
      onPick={(id) => {
        setPicked(hits.data?.items?.find((c) => c.id === id)?.name ?? "");
        onPick(id);
      }}
    />
  );
}
