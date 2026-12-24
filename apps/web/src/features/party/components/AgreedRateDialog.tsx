"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type SupplierPrice } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Icon, Input } from "@marunthagam/ui";
import { agreedRateForm, type AgreedRateForm, type AgreedRateValues } from "@marunthagam/validation";
import { useItems } from "@/features/catalog/queries";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError } from "@/lib/problem";
import { useSetAgreedRate } from "../queries";

const FIELD_FOR_CODE: Partial<Record<string, "agreedRate" | "itemId">> = { PURCHASE_RATE_INVALID: "agreedRate", PURCHASE_ITEM_NOT_FOUND: "itemId", PURCHASE_ITEM_INACTIVE: "itemId" };
const CONFLICT = "Someone else changed this just now. The list has been refreshed; close this and try again.";

/**
 * Set the agreed rate (PTR before GST) of one medicine for the supplier. Opened with a row ("Set rate" / "Change"): the
 * medicine is fixed. Opened without one ("Add agreed rate"): search a medicine (2+ letters) and pick it. Changing a rate
 * sends the row's version; if someone else changed it first the API says so. The same rate saved again changes nothing.
 */
export function AgreedRateDialog({ supplierId, row, open, onOpenChange }: { supplierId: string; row: SupplierPrice | null; open: boolean; onOpenChange: (open: boolean) => void }) {
  const set = useSetAgreedRate(supplierId);
  const [formError, setFormError] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [picked, setPicked] = useState<{ id: string; name: string } | null>(null);
  const q = searchTerm(useDebouncedValue(search));
  const results = useItems({ q, status: "ACTIVE" }, 0);
  const form = useForm<AgreedRateForm, unknown, AgreedRateValues>({ resolver: zodResolver(agreedRateForm), defaultValues: { itemId: "", agreedRate: "" } });
  const { errors, isSubmitting } = form.formState;

  useEffect(() => {
    if (!open) return;
    setFormError(null);
    setSearch("");
    setPicked(row?.itemId ? { id: row.itemId, name: row.itemName ?? "" } : null);
    form.reset({ itemId: row?.itemId ?? "", agreedRate: row?.agreedRate ? trimRate(row.agreedRate) : "" });
  }, [open, row, form]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await set.mutateAsync({ itemId: v.itemId, agreedRate: v.agreedRate, version: row?.version ?? undefined });
      onOpenChange(false);
    } catch (e) {
      setFormError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? CONFLICT : applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  const list = q && !picked ? (results.data?.items ?? []) : [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;

  return (
    <Dialog open={open} onOpenChange={(o) => !isSubmitting && onOpenChange(o)}>
      <DialogContent
        title={row?.agreedRate ? "Change agreed rate" : "Set agreed rate"}
        description="The purchase rate (PTR, before GST) agreed with this supplier."
        footer={
          <>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={isSubmitting}>
              Cancel
            </Button>
            <Button type="submit" form="agreed-rate-form" loading={isSubmitting} data-testid="agreed-rate-save">
              Save rate
            </Button>
          </>
        }
      >
        <form id="agreed-rate-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="agreed-rate-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="Medicine" error={errors.itemId?.message} required>
            {picked ? (
              <div className="flex h-9 items-center justify-between gap-2 rounded-ctl px-3 text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid="agreed-rate-item">
                <span className="truncate">{picked.name}</span>
                {!row && (
                  <Button type="button" variant="ghost" size="sm" onClick={() => { setPicked(null); form.setValue("itemId", ""); }}>
                    Change
                  </Button>
                )}
              </div>
            ) : (
              <div className="flex flex-col gap-1">
                <div className="relative flex items-center">
                  <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
                  <Input type="search" autoFocus value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search a medicine by name or code" aria-label="Search medicines" className="pl-9" data-testid="agreed-rate-search" />
                </div>
                {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
                {q && !results.isPending && list.length === 0 && <p className="text-[12.5px] text-ink-3">No medicine matches.</p>}
                {list.length > 0 && (
                  <ul className="max-h-48 divide-y divide-line overflow-auto rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]" data-testid="agreed-rate-results">
                    {list.map((i) => (
                      <li key={i.id}>
                        <button
                          type="button"
                          className="flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-[13.5px] hover:bg-hover focus-visible:bg-hover focus-visible:outline-none"
                          onClick={() => {
                            setPicked({ id: i.id ?? "", name: i.name ?? "" });
                            form.setValue("itemId", i.id ?? "", { shouldValidate: true });
                          }}
                        >
                          <span className="truncate">{i.name}</span>
                          {i.code && <span className="font-mono text-[12px] text-ink-3">{i.code}</span>}
                        </button>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            )}
          </Field>
          <Field label="Agreed rate (₹)" error={errors.agreedRate?.message} hint="Above 0, up to 4 decimals." required>
            <Controller control={form.control} name="agreedRate" render={({ field }) => <Input ref={field.ref} value={field.value} onChange={field.onChange} onBlur={field.onBlur} inputMode="decimal" autoComplete="off" maxLength={15} className="font-mono" data-testid="agreed-rate-input" />} />
          </Field>
        </form>
      </DialogContent>
    </Dialog>
  );
}

/** "93.5000" → "93.5" for editing: only trailing zeros of the fraction go; text work, no arithmetic on money. */
function trimRate(rate: string): string {
  return rate.includes(".") ? rate.replace(/0+$/, "").replace(/\.$/, "") : rate;
}
