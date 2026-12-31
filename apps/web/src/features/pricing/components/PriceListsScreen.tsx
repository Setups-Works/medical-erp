"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { PriceList } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, EmptyState, Field, Input, PageHeader, Skeleton } from "@marunthagam/ui";
import { priceListForm, type PriceListFormValues } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { usePriceLists, useSavePriceList } from "../priceListQueries";
import { PriceRatesPanel } from "./PriceRatesPanel";

const VIEW = "pricing.pricelist.view";
const MANAGE = "pricing.pricelist.manage";
const API_FIELDS = { PRICING_PRICE_LIST_NAME_INVALID: "name", PRICING_PRICE_LIST_NAME_TAKEN: "name" } as const;

function ListForm({ list, onDone }: { list?: PriceList; onDone: () => void }) {
  const save = useSavePriceList();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<PriceListFormValues>({ resolver: zodResolver(priceListForm), defaultValues: { name: list?.name ?? "", active: list?.active ?? true } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({ id: list?.id, version: list?.version ?? 0, name: v.name, active: v.active });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Name" error={errors.name?.message}>
        <Input autoFocus maxLength={80} data-testid="price-list-name" {...form.register("name")} />
      </Field>
      {list && (
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" {...form.register("active")} />
          <span>Active</span>
        </label>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="price-list-save">
          Save
        </Button>
      </div>
    </form>
  );
}

/**
 * Price lists (/wholesale/price-lists, PRC-02): named lists of selling rates before GST. A customer group can default to
 * one, and it fills the rate on that group's sales orders. Switched off, never deleted.
 */
export function PriceListsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.isError || permissions.has(VIEW);
  const canManage = permissions.has(MANAGE);
  const lists = usePriceLists(!permissions.isPending && allowed);
  const [editing, setEditing] = useState<PriceList | "new" | null>(null);
  const [openId, setOpenId] = useState("");
  const all = lists.data?.priceLists ?? [];
  const open = all.find((l) => l.id === openId);
  const header = (
    <PageHeader
      eyebrow="Wholesale"
      title="Price lists"
      description="Selling rates before GST, for the customer groups that use them."
      className="mb-0"
      actions={canManage ? <Button onClick={() => setEditing("new")} data-testid="price-list-add">Add price list</Button> : undefined}
    />
  );

  if (!permissions.isPending && !allowed) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see price lists. Ask the business owner if you need them.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4" data-testid="price-lists">
      {header}
      <FormSheet open={editing !== null} title={editing === "new" ? "Add price list" : "Edit price list"} onClose={() => setEditing(null)}>
        {editing !== null && <ListForm list={editing === "new" ? undefined : editing} onDone={() => setEditing(null)} />}
      </FormSheet>
      {lists.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void lists.refetch()}>Try again</Button>}>
          {problemMessage(lists.error, "Couldn't load the price lists.")}
        </Callout>
      ) : lists.isPending ? (
        <Skeleton className="h-40" />
      ) : all.length === 0 ? (
        <EmptyState title="No price lists yet." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {all.map((l) => (
            <li key={l.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-3" data-testid="price-list-row">
              <span className="min-w-0 flex-1">
                <span className={l.active ? "block truncate font-medium text-ink" : "block truncate font-medium text-ink-3"}>{l.name}</span>
                <span className="block text-[12.5px] text-ink-3">
                  {l.items} medicine{l.items === 1 ? "" : "s"}
                </span>
              </span>
              {!l.active && <Badge tint="amber">Switched off</Badge>}
              <Button variant="outline" size="sm" onClick={() => setOpenId(l.id ?? "")} aria-label={`Rates of ${l.name}`} aria-pressed={openId === l.id}>
                Rates
              </Button>
              {canManage && (
                <Button variant="ghost" size="sm" onClick={() => setEditing(l)} aria-label={`Edit ${l.name}`}>
                  Edit
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {open && <PriceRatesPanel key={open.id} list={open} canManage={canManage} />}
    </div>
  );
}
