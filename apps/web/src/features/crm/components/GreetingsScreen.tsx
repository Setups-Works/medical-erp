"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { GreetingBook } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, DataTable, DatePicker, Field, Input, PageHeader, formatDate } from "@marunthagam/ui";
import { festivalForm, greetingSettingsForm, type FestivalValues, type GreetingSettingsValues } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { CustomerPick, type PickedCustomer } from "./CustomerPick";
import { TemplatePicker } from "./TemplatePicker";

/** /crm/greetings (CRM-12): birthday, anniversary and festival messages. */
export function GreetingsScreen() {
  const qc = useQueryClient();
  const book = useQuery({ queryKey: keys.greetings, queryFn: () => api.get("/api/v1/crm/greetings") });
  const send = useMutation({ mutationFn: () => api.post("/api/v1/crm/greetings/send"), onSuccess: (data) => qc.setQueryData(keys.greetings, data) });
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM" title="Greetings" description="Only customers who agreed to WhatsApp get them. Turning that off on the customer stops them." />
      {book.isError && <Callout tone="critical">{problemMessage(book.error, "Couldn't load the greetings.")}</Callout>}
      {send.isError && <Callout tone="critical">{problemMessage(send.error, "Couldn't send the greetings.")}</Callout>}
      {book.data && !book.data.connected && <Callout tone="warning">WhatsApp is not connected, so no greeting leaves Marunthagam yet.</Callout>}
      {book.data && (
        <>
          <Settings book={book.data} />
          <div className="flex flex-wrap items-center gap-3 text-[12.5px] text-ink-3">
            <Button size="sm" loading={send.isPending} disabled={!book.data.connected} onClick={() => send.mutate()}>
              Send today&rsquo;s greetings
            </Button>
            <span>
              Sent {book.data.sent ?? 0} · not sent {book.data.notSent ?? 0}
            </span>
          </div>
          <Festivals />
          <DataTable
            label="Festivals"
            rows={book.data.festivals ?? []}
            getKey={(r) => r.id ?? ""}
            emptyTitle="No festivals yet."
            columns={[
              { key: "date", header: "Date", cell: (r) => (r.date ? formatDate(r.date) : "") },
              { key: "name", header: "Festival", cell: (r) => r.name },
              { key: "template", header: "Template", cell: (r) => r.template },
            ]}
          />
          <Occasions />
          <DataTable
            label="Customer dates"
            rows={book.data.occasions ?? []}
            getKey={(r) => r.partyId ?? ""}
            emptyTitle="No customer dates yet."
            columns={[
              { key: "customer", header: "Customer", cell: (r) => r.customer },
              { key: "birth", header: "Birthday", cell: (r) => (r.birthDate ? formatDate(r.birthDate) : "") },
              { key: "anniversary", header: "Anniversary", cell: (r) => (r.anniversaryDate ? formatDate(r.anniversaryDate) : "") },
              { key: "consent", header: "WhatsApp", cell: (r) => (r.consent ? <Badge tint="green">Agreed</Badge> : <Badge>No consent</Badge>) },
            ]}
          />
        </>
      )}
    </div>
  );
}

function Settings({ book }: { book: GreetingBook }) {
  // Nothing saved yet: offer the ready-made wishes, so one press sets both up.
  const untouched = !book.birthdayTemplate && !book.anniversaryTemplate;
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<GreetingSettingsValues>({ resolver: zodResolver(greetingSettingsForm), values: { birthdayTemplate: untouched ? "birthday_wish" : (book.birthdayTemplate ?? ""), anniversaryTemplate: untouched ? "anniversary_wish" : (book.anniversaryTemplate ?? ""), automatic: book.automatic ?? false } });
  const save = useMutation({
    mutationFn: (v: GreetingSettingsValues) => api.put("/api/v1/crm/greetings", { body: { birthdayTemplate: v.birthdayTemplate || undefined, anniversaryTemplate: v.anniversaryTemplate || undefined, automatic: v.automatic } }),
    onSuccess: (data) => qc.setQueryData(keys.greetings, data),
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
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3">
        {error && <Callout tone="critical">{error}</Callout>}
        <Controller control={form.control} name="birthdayTemplate" render={({ field }) => <TemplatePicker label="Birthday message" readyMade="birthday_wish" optional value={field.value ?? ""} onChange={field.onChange} error={errors.birthdayTemplate?.message} />} />
        <Controller control={form.control} name="anniversaryTemplate" render={({ field }) => <TemplatePicker label="Anniversary message" readyMade="anniversary_wish" optional value={field.value ?? ""} onChange={field.onChange} error={errors.anniversaryTemplate?.message} />} />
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

function Festivals() {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [festivalId, setFestivalId] = useState(() => crypto.randomUUID());
  const form = useForm<FestivalValues>({ resolver: zodResolver(festivalForm), defaultValues: { name: "", date: "", template: "festival_wish" } });
  const add = useMutation({
    mutationFn: (v: FestivalValues) => api.post("/api/v1/crm/greetings/festivals", { body: { id: festivalId, ...v } }),
    onSuccess: (data) => qc.setQueryData(keys.greetings, data),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await add.mutateAsync(v);
      setFestivalId(crypto.randomUUID());
      form.reset();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="p-4">
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="festival-form">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Festival" error={errors.name?.message}>
          <Input maxLength={100} {...form.register("name")} />
        </Field>
        <Field label="Date" error={errors.date?.message}>
          <Controller control={form.control} name="date" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
        </Field>
        <Controller control={form.control} name="template" render={({ field }) => <TemplatePicker label="Message" readyMade="festival_wish" value={field.value} onChange={field.onChange} error={errors.template?.message} />} />
        <div>
          <Button type="submit" size="sm" loading={add.isPending}>
            Add festival
          </Button>
        </div>
      </form>
    </Card>
  );
}

function Occasions() {
  const qc = useQueryClient();
  const [customer, setCustomer] = useState<PickedCustomer | null>(null);
  const [birthDate, setBirthDate] = useState("");
  const [anniversaryDate, setAnniversaryDate] = useState("");
  const save = useMutation({
    mutationFn: () => api.post("/api/v1/crm/greetings/occasions", { body: { partyId: customer?.id ?? "", birthDate: birthDate || undefined, anniversaryDate: anniversaryDate || undefined } }),
    onSuccess: (data) => {
      qc.setQueryData(keys.greetings, data);
      setCustomer(null);
      setBirthDate("");
      setAnniversaryDate("");
    },
  });
  return (
    <Card className="flex flex-col gap-3 p-4">
      <h2 className="text-[14px] font-medium text-ink">Customer dates</h2>
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the dates.")}</Callout>}
      <CustomerPick picked={customer} onPick={setCustomer} />
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Birthday">
          <DatePicker value={birthDate} onChange={setBirthDate} />
        </Field>
        <Field label="Anniversary">
          <DatePicker value={anniversaryDate} onChange={setAnniversaryDate} />
        </Field>
        <div className="self-end">
          <Button type="button" size="sm" loading={save.isPending} disabled={!customer || (!birthDate && !anniversaryDate)} onClick={() => save.mutate()}>
            Save dates
          </Button>
        </div>
      </div>
    </Card>
  );
}
