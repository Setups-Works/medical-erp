"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, Callout, Card, DataTable, Field, Input, PageHeader, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { loyaltyEntryForm, type LoyaltyEntryValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { CustomerPick, type PickedCustomer } from "./CustomerPick";

const TYPE: Record<string, string> = { EARN: "Earned", REDEEM: "Redeemed", ADJUST: "Adjusted" };

/** /crm/loyalty/transactions (CRM-04): points earned and redeemed. */
export function LoyaltyTransactionsScreen() {
  const [customer, setCustomer] = useState<PickedCustomer | null>(null);
  const partyId = customer?.id ?? "";
  const ledger = useQuery({
    queryKey: keys.loyaltyEntries(partyId),
    queryFn: () => api.get("/api/v1/crm/loyalty-entries", { query: { partyId: partyId || undefined } }),
  });
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM / Loyalty" title="Loyalty transactions" description="Choose a customer to see the balance, redeem points or correct them." />
      <CustomerPick picked={customer} onPick={setCustomer} />
      {ledger.isError && <Callout tone="critical">{problemMessage(ledger.error, "Couldn't load the points.")}</Callout>}
      {customer && ledger.data && (
        <Card className="flex flex-col gap-3 p-4">
          <p className="text-[14px] text-ink" data-testid="loyalty-balance">
            Balance: <strong>{ledger.data.balance ?? 0}</strong> points
          </p>
          <EntryForm key={partyId} partyId={partyId} />
        </Card>
      )}
      <DataTable
        label="Points history"
        rows={ledger.data?.items ?? []}
        getKey={(r) => r.id ?? ""}
        loading={ledger.isPending}
        emptyTitle="No points yet."
        columns={[
          { key: "at", header: "Date", cell: (r) => (r.at ? formatDate(r.at) : "") },
          { key: "customer", header: "Customer", cell: (r) => r.customer },
          { key: "type", header: "What", cell: (r) => TYPE[r.type ?? ""] ?? r.type },
          { key: "points", header: "Points", cell: (r) => r.points },
          { key: "value", header: "Value", cell: (r) => (r.value ? formatMoney(r.value) : "") },
          { key: "note", header: "Note", cell: (r) => r.note ?? "" },
        ]}
      />
    </div>
  );
}

function EntryForm({ partyId }: { partyId: string }) {
  const manage = usePermissions().has("crm.loyalty.manage");
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [entryId, setEntryId] = useState(() => crypto.randomUUID());
  const form = useForm<LoyaltyEntryValues>({ resolver: zodResolver(loyaltyEntryForm), defaultValues: { type: "REDEEM", points: "", note: "" } });
  const add = useMutation({
    mutationFn: (v: LoyaltyEntryValues) => api.post("/api/v1/crm/loyalty-entries", { body: { id: entryId, partyId, type: v.type, points: Number(v.points), note: v.note || undefined } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["crm", "loyalty-entries"] }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await add.mutateAsync(v);
      setEntryId(crypto.randomUUID());
      form.reset();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="loyalty-entry">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Action">
        <Controller control={form.control} name="type" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={[{ value: "REDEEM", label: "Redeem" }, ...(manage ? [{ value: "ADJUST", label: "Adjust" }] : [])]} />} />
      </Field>
      <Field label="Points" error={errors.points?.message}>
        <Input inputMode="numeric" {...form.register("points")} />
      </Field>
      <Field label="Note" error={errors.note?.message}>
        <Input maxLength={200} {...form.register("note")} />
      </Field>
      <div>
        <Button type="submit" size="sm" loading={add.isPending}>
          Save
        </Button>
      </div>
    </form>
  );
}
