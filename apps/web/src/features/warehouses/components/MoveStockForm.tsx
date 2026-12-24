"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { LocationLine, Warehouse } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { locationMoveForm, NOT_ASSIGNED, type LocationMoveForm } from "@marunthagam/validation";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError } from "@/lib/problem";
import { useMoveStock } from "../queries";

const NOT_ASSIGNED_LABEL = "Not assigned to a warehouse";

/** Move some of one batch from the location it is in to another warehouse of the same branch, in the side drawer. */
export function MoveStockForm({ line, warehouses, onDone }: { line: LocationLine; warehouses: Warehouse[]; onDone: () => void }) {
  const move = useMoveStock();
  const idem = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const here = line.warehouseId ?? NOT_ASSIGNED;
  const form = useForm<LocationMoveForm>({ resolver: zodResolver(locationMoveForm), defaultValues: { batchId: line.batchId ?? "", from: here, to: "", qty: "", note: "" } });
  const { errors, isSubmitting } = form.formState;
  // Only the batch's own branch: a move never crosses branches. The target must be open; the source is fixed to this line.
  const mine = warehouses.filter((w) => w.branchId === line.branchId);
  const toOptions = [{ value: NOT_ASSIGNED, label: NOT_ASSIGNED_LABEL }, ...mine.filter((w) => w.active).map((w) => ({ value: w.id ?? "", label: `${w.name}${w.coldRoom ? " (cold room)" : ""}` }))].filter((o) => o.value !== here);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await move.mutateAsync({
        body: { batchId: v.batchId, fromWarehouseId: v.from === NOT_ASSIGNED ? undefined : v.from, toWarehouseId: v.to === NOT_ASSIGNED ? undefined : v.to, qty: v.qty.trim(), note: v.note.trim() || undefined },
        idempotencyKey: idem.get(),
      });
      idem.reset();
      onDone();
    } catch (e) {
      idem.reset();
      setFormError(applyApiError(e, form.setError, { INVENTORY_LOCATION_INSUFFICIENT: "qty", INVENTORY_LOCATION_SAME: "to", INVENTORY_LOCATION_INACTIVE: "to", INVENTORY_LOCATION_OTHER_BRANCH: "to", INVENTORY_LOCATION_NOT_FOUND: "to" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="move-stock-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="text-[13.5px] text-ink">
        <p className="font-medium">{line.itemName}</p>
        <p className="text-[12.5px] text-ink-3">
          Batch {line.batchNo} · {line.branchName} · now in {line.warehouseName ?? NOT_ASSIGNED_LABEL}: <span className="font-mono">{line.qty}</span>
        </p>
      </div>
      <Field label="Move to" error={errors.to?.message}>
        <Controller control={form.control} name="to" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={toOptions} placeholder="Choose a location" />} />
      </Field>
      <Field label="Quantity" error={errors.qty?.message} hint={`Up to ${line.qty} can be moved.`}>
        <Input inputMode="decimal" autoComplete="off" autoFocus className="font-mono" {...form.register("qty")} />
      </Field>
      <Field label="Note (optional)" error={errors.note?.message}>
        <Input autoComplete="off" {...form.register("note")} />
      </Field>
      <div className="flex items-center justify-end gap-2">
        <Button variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting}>
          Move stock
        </Button>
      </div>
    </form>
  );
}
