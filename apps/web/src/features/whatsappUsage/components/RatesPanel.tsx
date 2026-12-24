"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { WhatsAppRate } from "@marunthagam/api-client";
import { Button, Callout, Card, DataTable, DatePicker, Field, Input, Select, formatDate, type TableColumn } from "@marunthagam/ui";
import { whatsappRateForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useSetRate, useWhatsAppRates, useWhatsAppSummary } from "../queries";
import { todayIso } from "../utils";

/** The per-message rate of each Meta category, effective from a date. Cost on the Usage tab is the rate in force on the day each message went. The published India rates differ between sources, so none is built in. */
export function RatesPanel() {
  const rates = useWhatsAppRates();
  const summary = useWhatsAppSummary("");
  const save = useSetRate();
  const [category, setCategory] = useState("UTILITY");
  const [rate, setRate] = useState("");
  const [from, setFrom] = useState(todayIso());
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const canManage = summary.data?.canManage ?? false;
  const labels = Object.fromEntries((summary.data?.categories ?? []).map((c) => [c.code ?? "", c.label ?? ""]));
  const submit = () => {
    const found: Record<string, string> = {};
    const check = whatsappRateForm.safeParse({ category, rate, effectiveFrom: from });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ category, rate: rate.trim(), effectiveFrom: from }, { onSuccess: () => { toast.success("Rate saved."); setRate(""); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the rate.")) });
  };
  const columns: TableColumn<WhatsAppRate>[] = [
    { key: "cat", header: "Category", cell: (r) => labels[r.category ?? ""] ?? r.category },
    { key: "from", header: "From", cell: (r) => formatDate(r.effectiveFrom ?? "") },
    { key: "rate", header: "Per message", numeric: true, cell: (r) => r.rate },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="wa-rates">
      <Callout tone="info">Enter the per-message price your WhatsApp provider charges for each category (Meta&rsquo;s price list for India, plus any provider margin). Cost on the Usage tab is an estimate from these rates; your provider&rsquo;s bill decides.</Callout>
      {canManage && (
        <Card className="grid gap-3 p-4 sm:grid-cols-4 sm:items-end">
          {error && <div className="sm:col-span-4"><Callout tone="critical" data-testid="wa-rate-error">{error}</Callout></div>}
          <Field label="Category" error={errors.category}><Select value={category} onValueChange={setCategory} options={(summary.data?.categories ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} data-testid="wa-rate-category" /></Field>
          <Field label="Rate per message" error={errors.rate}><Input inputMode="decimal" value={rate} onChange={(e) => setRate(e.target.value)} data-testid="wa-rate-value" /></Field>
          <Field label="From" error={errors.effectiveFrom}><DatePicker value={from} onChange={setFrom} /></Field>
          <div><Button onClick={submit} loading={save.isPending} data-testid="wa-rate-save">Save rate</Button></div>
        </Card>
      )}
      {rates.isError ? <Callout tone="critical">{problemMessage(rates.error, "Couldn’t load the rates.")}</Callout> : (
        <DataTable label="Per-message rates" rows={rates.data ?? []} getKey={(r) => `${r.category}-${r.effectiveFrom}`} columns={columns} loading={rates.isPending} emptyTitle="No rate entered yet." data-testid="wa-rate-table" />
      )}
    </div>
  );
}
