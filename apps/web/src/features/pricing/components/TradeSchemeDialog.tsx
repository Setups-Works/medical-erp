"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type TradeScheme } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Dialog, DialogContent, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { tradeSchemeForm, TRADE_NAME_MAX, TRADE_NOTES_MAX, type TradeSchemeForm, type TradeSchemeValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateTradeScheme, useUpdateTradeScheme, type TradeKind } from "../queries";
import { KIND_OPTIONS, kindHelp, qtyText } from "../utils";
import { ItemPicker, type Picked } from "./ItemPicker";
import { RetailerPicker } from "./RetailerPicker";

type FieldName = keyof TradeSchemeForm;
const FIELD_FOR_CODE: Partial<Record<string, FieldName>> = {
  PRICING_ITEM_NOT_FOUND: "itemId",
  PRICING_ITEM_INACTIVE: "itemId",
  PRICING_PARTY_NOT_FOUND: "partyId",
  PRICING_PARTY_INACTIVE: "partyId",
  PRICING_DATES_INVALID: "validTo",
  PRICING_DISCOUNT_INVALID: "discountPct",
  PRICING_AMOUNT_INVALID: "minSpend",
  PRICING_QTY_INVALID: "freeQty",
  PRICING_SCHEME_NAME_INVALID: "name",
};
const CONFLICT = "Someone else changed this just now. The list has been refreshed; close this and try again.";

/**
 * Add a trade scheme, or change one (opened with a row: kind, medicine and retailer are fixed; it can be switched off or
 * on). Same rules as the API (packages/validation pricing.ts). An overlap with another active scheme of the same scope is
 * answered by the API and shown above the form. Keyboard: every control is reachable by Tab; Esc closes.
 */
export function TradeSchemeDialog({ row, open, onOpenChange, today }: { row: TradeScheme | null; open: boolean; onOpenChange: (open: boolean) => void; today: string }) {
  const create = useCreateTradeScheme();
  const update = useUpdateTradeScheme();
  const [formError, setFormError] = useState<string | null>(null);
  const [item, setItem] = useState<Picked>(null);
  const [party, setParty] = useState<Picked>(null);
  const [freeItem, setFreeItem] = useState<Picked>(null);
  const form = useForm<TradeSchemeForm, unknown, TradeSchemeValues>({
    resolver: zodResolver(tradeSchemeForm),
    defaultValues: { name: "", kind: "ITEM_PERCENT", itemId: "", partyId: "", minSpend: "", discountPct: "", freeItemId: "", freeQty: "", validFrom: today, validTo: "", active: true, notes: "" },
  });
  const { errors, isSubmitting } = form.formState;
  const kind = form.watch("kind") as TradeKind;
  const notes = form.watch("notes");

  useEffect(() => {
    if (!open) return;
    setFormError(null);
    setItem(row?.itemId ? { id: row.itemId, name: row.itemName ?? "" } : null);
    setParty(row?.partyId ? { id: row.partyId, name: row.partyName ?? "" } : null);
    setFreeItem(row?.freeItemId ? { id: row.freeItemId, name: row.freeItemName ?? "" } : null);
    form.reset({
      name: row?.name ?? "",
      kind: (row?.kind as TradeKind | undefined) ?? "ITEM_PERCENT",
      itemId: row?.itemId ?? "",
      partyId: row?.partyId ?? "",
      minSpend: row?.minSpend ?? "",
      discountPct: qtyText(row?.discountPct),
      freeItemId: row?.freeItemId ?? "",
      freeQty: qtyText(row?.freeQty),
      validFrom: row?.validFrom ?? today,
      validTo: row?.validTo ?? "",
      active: row?.active ?? true,
      notes: row?.notes ?? "",
    });
  }, [open, row, form, today]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    const pct = v.kind !== "VALUE_FREE_GOODS";
    const spend = v.kind !== "ITEM_PERCENT";
    const body = {
      name: v.name,
      minSpend: spend ? v.minSpend : undefined,
      discountPct: pct ? v.discountPct : undefined,
      freeItemId: v.kind === "VALUE_FREE_GOODS" ? v.freeItemId : undefined,
      freeQty: v.kind === "VALUE_FREE_GOODS" ? v.freeQty : undefined,
      validFrom: v.validFrom,
      validTo: v.validTo || undefined,
      notes: v.notes || undefined,
    };
    try {
      if (row?.id) await update.mutateAsync({ id: row.id, version: row.version ?? 0, body: { ...body, active: v.active } });
      else await create.mutateAsync({ ...body, kind: v.kind, itemId: v.itemId || undefined, partyId: v.partyId || undefined });
      onOpenChange(false);
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") setFormError(CONFLICT);
      else setFormError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  const pick = (name: "itemId" | "partyId" | "freeItemId", set: (p: Picked) => void) => (p: Picked) => {
    set(p);
    form.setValue(name, p?.id ?? "", { shouldValidate: Boolean(p) });
  };

  return (
    <Dialog open={open} onOpenChange={(o) => !isSubmitting && onOpenChange(o)}>
      <DialogContent
        title={row ? "Change scheme" : "Add trade scheme"}
        description="A scheme % on a medicine, or a reward for spending. A retailer's own scheme replaces the general one."
        footer={
          <>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={isSubmitting}>
              Cancel
            </Button>
            <Button type="submit" form="trade-form" loading={isSubmitting} data-testid="trade-save">
              Save scheme
            </Button>
          </>
        }
      >
        <form id="trade-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="trade-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="Name" error={errors.name?.message} hint={`${form.watch("name")?.length ?? 0} / ${TRADE_NAME_MAX}`} required>
            <Input autoComplete="off" maxLength={TRADE_NAME_MAX} {...form.register("name")} data-testid="trade-name" />
          </Field>
          <Field label="Kind" error={errors.kind?.message} hint={kindHelp(kind)} required>
            <Controller control={form.control} name="kind" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={KIND_OPTIONS} disabled={Boolean(row)} />} />
          </Field>
          <ItemPicker
            label={kind === "ITEM_PERCENT" ? "Medicine" : "Spend counted on"}
            value={item}
            onChange={pick("itemId", setItem)}
            error={errors.itemId?.message}
            required={kind === "ITEM_PERCENT"}
            optional={kind !== "ITEM_PERCENT"}
            hint={kind !== "ITEM_PERCENT" && !item ? "Leave empty to count the whole bill." : undefined}
            locked={Boolean(row)}
            testId="trade-item"
          />
          <RetailerPicker value={party} onChange={pick("partyId", setParty)} error={errors.partyId?.message} locked={Boolean(row)} />
          {kind !== "ITEM_PERCENT" && (
            <Field label="Spend at least (₹)" error={errors.minSpend?.message} hint="Before scheme discounts and GST." required>
              <Input inputMode="decimal" autoComplete="off" maxLength={13} className="font-mono" {...form.register("minSpend")} data-testid="trade-spend" />
            </Field>
          )}
          {kind !== "VALUE_FREE_GOODS" && (
            <Field label="Discount %" error={errors.discountPct?.message} required>
              <Input inputMode="decimal" autoComplete="off" maxLength={6} className="font-mono" {...form.register("discountPct")} data-testid="trade-pct" />
            </Field>
          )}
          {kind === "VALUE_FREE_GOODS" && (
            <>
              <ItemPicker label="Free medicine" value={freeItem} onChange={pick("freeItemId", setFreeItem)} error={errors.freeItemId?.message} required testId="trade-free-item" />
              <Field label="Free quantity" error={errors.freeQty?.message} hint="Given once per bill." required>
                <Input inputMode="decimal" autoComplete="off" maxLength={9} className="font-mono" {...form.register("freeQty")} data-testid="trade-free-qty" />
              </Field>
            </>
          )}
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="First day" error={errors.validFrom?.message} required>
              <Controller control={form.control} name="validFrom" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
            </Field>
            <Field label="Last day" error={errors.validTo?.message} hint="Leave empty to keep it running." optional>
              <Controller control={form.control} name="validTo" render={({ field }) => <DatePicker value={field.value || undefined} onChange={field.onChange} min={form.getValues("validFrom")} placeholder="No end" />} />
            </Field>
          </div>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${TRADE_NOTES_MAX}`} optional>
            <Textarea rows={2} maxLength={TRADE_NOTES_MAX} {...form.register("notes")} />
          </Field>
          {row && (
            <label className="flex items-center gap-2 text-[13.5px] text-ink">
              <Checkbox {...form.register("active")} data-testid="trade-active" />
              Scheme is on
            </label>
          )}
        </form>
      </DialogContent>
    </Dialog>
  );
}
