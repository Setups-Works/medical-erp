"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type FreeQtyScheme } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Dialog, DialogContent, Field, Icon, Input, Select, Textarea } from "@marunthagam/ui";
import { freeQtySchemeForm, SCHEME_NOTES_MAX, type FreeQtySchemeForm, type FreeQtySchemeValues } from "@marunthagam/validation";
import { useItems } from "@/features/catalog/queries";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError } from "@/lib/problem";
import { useCreateFreeQtyScheme, useUpdateFreeQtyScheme, type SchemeUse } from "../queries";
import { USE_OPTIONS, qtyText, schemeText } from "../utils";

type FieldName = keyof FreeQtySchemeForm;
const FIELD_FOR_CODE: Partial<Record<string, FieldName>> = {
  PRICING_ITEM_NOT_FOUND: "itemId",
  PRICING_ITEM_INACTIVE: "itemId",
  PRICING_DATES_INVALID: "validTo",
};
const CONFLICT = "Someone else changed this just now. The list has been refreshed; close this and try again.";

/**
 * Add a free-quantity scheme, or change one (opened with a row: the medicine is fixed, and the scheme can be switched
 * off or on). Same rules as the API (packages/validation pricing.ts). An overlap with another active scheme of the
 * medicine is answered by the API and shown above the form. Keyboard: every control is reachable by Tab; Esc closes.
 */
export function SchemeDialog({ row, open, onOpenChange, today }: { row: FreeQtyScheme | null; open: boolean; onOpenChange: (open: boolean) => void; today: string }) {
  const create = useCreateFreeQtyScheme();
  const update = useUpdateFreeQtyScheme();
  const [formError, setFormError] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [picked, setPicked] = useState<{ id: string; name: string } | null>(null);
  const q = searchTerm(useDebouncedValue(search));
  const results = useItems({ q, status: "ACTIVE" }, 0);
  const form = useForm<FreeQtySchemeForm, unknown, FreeQtySchemeValues>({
    resolver: zodResolver(freeQtySchemeForm),
    defaultValues: { itemId: "", appliesTo: "SALE", buyQty: "", freeQty: "", validFrom: today, validTo: "", active: true, notes: "" },
  });
  const { errors, isSubmitting } = form.formState;
  const [buyQty, freeQty, notes] = form.watch(["buyQty", "freeQty", "notes"]);

  useEffect(() => {
    if (!open) return;
    setFormError(null);
    setSearch("");
    setPicked(row?.itemId ? { id: row.itemId, name: row.itemName ?? "" } : null);
    form.reset({
      itemId: row?.itemId ?? "",
      appliesTo: (row?.appliesTo as SchemeUse | undefined) ?? "SALE",
      buyQty: qtyText(row?.buyQty),
      freeQty: qtyText(row?.freeQty),
      validFrom: row?.validFrom ?? today,
      validTo: row?.validTo ?? "",
      active: row?.active ?? true,
      notes: row?.notes ?? "",
    });
  }, [open, row, form, today]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    const body = { appliesTo: v.appliesTo, buyQty: v.buyQty, freeQty: v.freeQty, validFrom: v.validFrom, validTo: v.validTo || undefined, notes: v.notes || undefined };
    try {
      if (row?.id) {
        await update.mutateAsync({ id: row.id, version: row.version ?? 0, body: { ...body, active: v.active } });
      } else {
        await create.mutateAsync({ ...body, itemId: v.itemId });
      }
      onOpenChange(false);
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") setFormError(CONFLICT);
      else setFormError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  const list = q && !picked ? (results.data?.items ?? []) : [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const preview = buyQty && freeQty && !errors.buyQty && !errors.freeQty ? schemeText(buyQty, freeQty) : null;

  return (
    <Dialog open={open} onOpenChange={(o) => !isSubmitting && onOpenChange(o)}>
      <DialogContent
        title={row ? "Change scheme" : "Add free-quantity scheme"}
        description="Buy a quantity, get some free. Free stock counts only for whole slabs bought (rule to be confirmed)."
        footer={
          <>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={isSubmitting}>
              Cancel
            </Button>
            <Button type="submit" form="scheme-form" loading={isSubmitting} data-testid="scheme-save">
              Save scheme
            </Button>
          </>
        }
      >
        <form id="scheme-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="scheme-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="Medicine" error={errors.itemId?.message} required>
            {picked ? (
              <div className="flex h-9 items-center justify-between gap-2 rounded-ctl px-3 text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid="scheme-item">
                <span className="truncate">{picked.name}</span>
                {!row && (
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    onClick={() => {
                      setPicked(null);
                      form.setValue("itemId", "");
                    }}
                  >
                    Change
                  </Button>
                )}
              </div>
            ) : (
              <div className="flex flex-col gap-1">
                <div className="relative flex items-center">
                  <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
                  <Input type="search" autoFocus value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search a medicine by name or code" aria-label="Search medicines" className="pl-9" data-testid="scheme-search" />
                </div>
                {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
                {q && !results.isPending && list.length === 0 && <p className="text-[12.5px] text-ink-3">No medicine matches.</p>}
                {list.length > 0 && (
                  <ul className="max-h-48 divide-y divide-line overflow-auto rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]" data-testid="scheme-results">
                    {list.map((i) => (
                      <li key={i.id}>
                        <Button
                          type="button"
                          variant="ghost"
                          className="h-auto w-full justify-between rounded-none px-3 py-2 text-left text-[13.5px] font-normal"
                          onClick={() => {
                            setPicked({ id: i.id ?? "", name: i.name ?? "" });
                            form.setValue("itemId", i.id ?? "", { shouldValidate: true });
                          }}
                        >
                          <span className="truncate">{i.name}</span>
                          {i.code && <span className="font-mono text-[12px] text-ink-3">{i.code}</span>}
                        </Button>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            )}
          </Field>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Buy quantity" error={errors.buyQty?.message} required>
              <Input inputMode="decimal" autoComplete="off" maxLength={9} className="font-mono" {...form.register("buyQty")} data-testid="scheme-buy" />
            </Field>
            <Field label="Free quantity" error={errors.freeQty?.message} hint="0.5 for a half (loose units)." required>
              <Input inputMode="decimal" autoComplete="off" maxLength={9} className="font-mono" {...form.register("freeQty")} data-testid="scheme-free" />
            </Field>
          </div>
          {preview && (
            <p className="text-[13px] text-ink-2" data-testid="scheme-preview">
              {preview}
            </p>
          )}
          <Field label="Used on" error={errors.appliesTo?.message} required>
            <Controller control={form.control} name="appliesTo" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={USE_OPTIONS} />} />
          </Field>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="First day" error={errors.validFrom?.message} required>
              <Controller control={form.control} name="validFrom" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
            </Field>
            <Field label="Last day" error={errors.validTo?.message} hint="Leave empty to keep it running." optional>
              <Controller control={form.control} name="validTo" render={({ field }) => <DatePicker value={field.value || undefined} onChange={field.onChange} min={form.getValues("validFrom")} placeholder="No end" />} />
            </Field>
          </div>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${SCHEME_NOTES_MAX}`} optional>
            <Textarea rows={2} maxLength={SCHEME_NOTES_MAX} {...form.register("notes")} />
          </Field>
          {row && (
            <label className="flex items-center gap-2 text-[13.5px] text-ink">
              <Checkbox {...form.register("active")} data-testid="scheme-active" />
              Scheme is on
            </label>
          )}
        </form>
      </DialogContent>
    </Dialog>
  );
}
