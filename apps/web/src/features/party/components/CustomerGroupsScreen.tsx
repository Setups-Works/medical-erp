"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { CustomerGroup } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, EmptyState, Field, Input, PageHeader, Select, Skeleton, formatMoney } from "@marunthagam/ui";
import { customerGroupForm, type CustomerGroupFormValues } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCustomerGroupOptions, useCustomerGroups, useSaveCustomerGroup } from "../groupQueries";

const VIEW = "party.group.view";
const MANAGE = "party.group.manage";
// Radix selects take no empty value.
const NONE = "none";

const API_FIELDS = {
  PARTY_GROUP_NAME_INVALID: "name",
  PARTY_GROUP_NAME_TAKEN: "name",
  PARTY_GROUP_DISCOUNT_INVALID: "discountPct",
  PARTY_GROUP_MAX_DISCOUNT_INVALID: "maxDiscountPct",
  PARTY_GROUP_LIMIT_INVALID: "creditLimit",
  PARTY_GROUP_DAYS_INVALID: "creditDays",
  PARTY_GROUP_TYPE_INVALID: "groupType",
  PARTY_GROUP_PRICE_LIST_INVALID: "priceListId",
} as const;

function GroupForm({ group, onDone }: { group?: CustomerGroup; onDone: () => void }) {
  const save = useSaveCustomerGroup();
  const options = useCustomerGroupOptions(true);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CustomerGroupFormValues>({
    resolver: zodResolver(customerGroupForm),
    defaultValues: {
      name: group?.name ?? "",
      discountPct: group?.discountPct ?? "",
      maxDiscountPct: group?.maxDiscountPct ?? "",
      creditLimit: group?.creditLimit ?? "",
      creditDays: group?.creditDays == null ? "" : String(group.creditDays),
      active: group?.active ?? true,
      groupType: group?.groupType ?? "",
      priceListId: group?.priceListId ?? "",
    },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({
        id: group?.id,
        version: group?.version ?? 0,
        body: { name: v.name, discountPct: v.discountPct || undefined, maxDiscountPct: v.maxDiscountPct || undefined, creditLimit: v.creditLimit || undefined, creditDays: v.creditDays === "" ? undefined : Number(v.creditDays), active: v.active, groupType: v.groupType || undefined, priceListId: v.priceListId || undefined },
      });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Name" error={errors.name?.message}>
        <Input autoFocus maxLength={100} data-testid="group-name" {...form.register("name")} />
      </Field>
      <Field label="Type" error={errors.groupType?.message} hint="Optional.">
        <Controller
          control={form.control}
          name="groupType"
          render={({ field }) => (
            <Select value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={[{ value: NONE, label: "Not set" }, ...(options.data?.types ?? []).map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))]} data-testid="group-type" />
          )}
        />
      </Field>
      <Field label="Price list" error={errors.priceListId?.message} hint="Fills the rate on this group's sales orders.">
        <Controller
          control={form.control}
          name="priceListId"
          render={({ field }) => {
            const active = options.data?.priceLists ?? [];
            const kept = group?.priceListId && !active.some((l) => l.id === group.priceListId) ? [{ value: group.priceListId, label: `${group.priceListName} (switched off)` }] : [];
            return <Select value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={[{ value: NONE, label: "No price list" }, ...kept, ...active.map((l) => ({ value: l.id ?? "", label: l.name ?? "" }))]} data-testid="group-price-list" />;
          }}
        />
      </Field>
      <Field label="Discount %" error={errors.discountPct?.message} hint="Optional.">
        <Input inputMode="decimal" className="font-mono" data-testid="group-discount" {...form.register("discountPct")} />
      </Field>
      <Field label="Maximum discount (%)" error={errors.maxDiscountPct?.message} hint="Optional cap for this customer group.">
        <Input inputMode="decimal" className="font-mono" data-testid="group-max-discount" {...form.register("maxDiscountPct")} />
      </Field>
      <Field label="Credit limit (₹)" error={errors.creditLimit?.message} hint="Optional.">
        <Input inputMode="decimal" className="font-mono" data-testid="group-limit" {...form.register("creditLimit")} />
      </Field>
      <Field label="Credit days" error={errors.creditDays?.message} hint="Optional.">
        <Input inputMode="numeric" className="font-mono" data-testid="group-days" {...form.register("creditDays")} />
      </Field>
      {group && (
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" {...form.register("active")} />
          <span>Active</span>
        </label>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="group-save">
          Save
        </Button>
      </div>
    </form>
  );
}

/** Customer groups (/masters/customer-groups, PTY-12): add, change and switch off. Nothing is deleted. */
export function CustomerGroupsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.isError || permissions.has(VIEW);
  const canManage = permissions.has(MANAGE);
  const groups = useCustomerGroups(!permissions.isPending && allowed);
  const options = useCustomerGroupOptions(!permissions.isPending && allowed);
  const [editing, setEditing] = useState<CustomerGroup | "new" | null>(null);
  const list = groups.data?.groups ?? [];
  const header = (
    <PageHeader
      eyebrow="Masters"
      title="Customer groups"
      description="Retailers, hospitals and individuals, with the discount and credit terms each group usually gets."
      className="mb-0"
      actions={canManage ? <Button onClick={() => setEditing("new")} data-testid="group-add">Add group</Button> : undefined}
    />
  );

  if (!permissions.isPending && !allowed) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see customer groups. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4" data-testid="customer-groups">
      {header}
      <Callout tone="info" data-testid="group-terms-note">
        A group&rsquo;s credit limit and credit days apply to customers who have none of their own (see Customer credit limit). The group&rsquo;s price list and discount fill in on a new sales order.
      </Callout>
      <FormSheet open={editing !== null} title={editing === "new" ? "Add group" : "Edit group"} onClose={() => setEditing(null)}>
        {editing !== null && <GroupForm group={editing === "new" ? undefined : editing} onDone={() => setEditing(null)} />}
      </FormSheet>
      {groups.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void groups.refetch()}>Try again</Button>}>
          {problemMessage(groups.error, "Couldn't load the customer groups.")}
        </Callout>
      ) : groups.isPending ? (
        <Skeleton className="h-40" />
      ) : list.length === 0 ? (
        <EmptyState title="No customer groups yet." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {list.map((g) => (
            <li key={g.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-3" data-testid="group-row">
              <span className={g.active ? "min-w-0 flex-1 text-ink" : "min-w-0 flex-1 text-ink-3"}>
                <span className="block truncate font-medium">{g.name}</span>
                <span className="block text-[12.5px] text-ink-3">
                  {[g.groupType && (options.data?.types?.find((t) => t.code === g.groupType)?.label ?? g.groupType), g.priceListName && `price list ${g.priceListName}`, g.discountPct && `${g.discountPct}% discount`, g.maxDiscountPct && `${g.maxDiscountPct}% max`, g.creditLimit && `limit ${formatMoney(g.creditLimit)}`, g.creditDays != null && `${g.creditDays} days`, `${g.customers} customer${g.customers === 1 ? "" : "s"}`].filter(Boolean).join(" · ")}
                </span>
              </span>
              {!g.active && <Badge tint="amber">Switched off</Badge>}
              {canManage && (
                <Button variant="outline" size="sm" onClick={() => setEditing(g)} aria-label={`Edit ${g.name}`}>
                  Edit
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
