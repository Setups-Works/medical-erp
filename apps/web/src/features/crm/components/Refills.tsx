"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { RefillBook } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, DataTable, Field, Input, formatDate } from "@marunthagam/ui";
import { refillForm, type RefillValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { TemplatePicker } from "./TemplatePicker";

const STATUS: Record<string, string> = { SENT: "Sent", FAILED: "Failed", NOT_SENT: "Not sent" };

export function Refills() {
  const allowed = usePermissions().has("crm.refill.manage");
  const qc = useQueryClient();
  const book = useQuery({ queryKey: keys.refills, queryFn: () => api.get("/api/v1/crm/refills"), enabled: allowed });
  const send = useMutation({ mutationFn: () => api.post("/api/v1/crm/refills/send"), onSuccess: (data) => qc.setQueryData(keys.refills, data) });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see refill reminders.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      {book.isError && <Callout tone="critical">{problemMessage(book.error, "Couldn't load the refills.")}</Callout>}
      {send.isError && <Callout tone="critical">{problemMessage(send.error, "Couldn't send the reminders.")}</Callout>}
      {book.data && !book.data.connected && <Callout tone="warning">WhatsApp is not connected, so no reminder leaves Marunthagam yet. Call the customers on this list.</Callout>}
      {book.data && <Settings book={book.data} />}
      <div>
        <Button size="sm" loading={send.isPending} disabled={!book.data?.connected || !book.data?.template} onClick={() => send.mutate()}>
          Send reminders now
        </Button>
      </div>
      <DataTable
        label="Refills due"
        rows={book.data?.items ?? []}
        getKey={(r) => r.partyId ?? ""}
        loading={book.isPending}
        emptyTitle="No refill is due."
        columns={[
          { key: "due", header: "Due", cell: (r) => (r.dueDate ? formatDate(r.dueDate) : "") },
          { key: "customer", header: "Customer", cell: (r) => r.customer },
          { key: "medicines", header: "Medicines", numeric: true, cell: (r) => r.medicines },
          { key: "consent", header: "WhatsApp", cell: (r) => (r.consent ? <Badge tint="green">Agreed</Badge> : <Badge>No consent</Badge>) },
          { key: "last", header: "Last reminder", cell: (r) => (r.lastStatus ? STATUS[r.lastStatus] : "") },
        ]}
      />
    </div>
  );
}

function Settings({ book }: { book: RefillBook }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<RefillValues>({ resolver: zodResolver(refillForm), values: { template: book.template ?? "refill_reminder", daysBefore: String(book.daysBefore ?? 3), automatic: book.automatic ?? false } });
  const save = useMutation({
    mutationFn: (v: RefillValues) => api.put("/api/v1/crm/refills", { body: { template: v.template || undefined, daysBefore: Number(v.daysBefore), automatic: v.automatic } }),
    onSuccess: (data) => qc.setQueryData(keys.refills, data),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="p-4">
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="refill-form">
        {error && <Callout tone="critical">{error}</Callout>}
        {save.isSuccess && <Callout tone="info">Saved.</Callout>}
        <Controller control={form.control} name="template" render={({ field }) => <TemplatePicker label="Message" readyMade="refill_reminder" value={field.value} onChange={field.onChange} error={errors.template?.message} />} />
        <Field label="Days before it is due" error={errors.daysBefore?.message}>
          <Input inputMode="numeric" {...form.register("daysBefore")} />
        </Field>
        <label className="flex items-center gap-2 text-[13.5px] text-ink">
          <Checkbox {...form.register("automatic")} />
          Send every morning
        </label>
        <div>
          <Button type="submit" size="sm" loading={save.isPending}>
            Save settings
          </Button>
        </div>
      </form>
    </Card>
  );
}
