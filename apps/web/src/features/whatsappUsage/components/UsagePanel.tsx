"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { WhatsAppUsageTotal } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataTable, Field, Input, Select, formatMoney, type TableColumn } from "@marunthagam/ui";
import { whatsappCapForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useSetCap, useWhatsAppSummary } from "../queries";
import { recentMonths } from "../utils";

const STATE_TEXT: Record<string, string> = { NONE: "No cap set.", OK: "Within the cap.", ALERT: "Close to the cap.", LIMIT: "Cap reached: no more messages go this month." };

function totalsTable(label: string, rows: WhatsAppUsageTotal[], names?: Record<string, string>) {
  const columns: TableColumn<WhatsAppUsageTotal>[] = [
    { key: "name", header: label, cell: (r) => names?.[r.key ?? ""] ?? (r.label || r.key) },
    { key: "n", header: "Messages", numeric: true, cell: (r) => r.messages },
    { key: "sent", header: "Sent", numeric: true, cell: (r) => r.sent },
    { key: "cost", header: "Cost", numeric: true, cell: (r) => formatMoney(r.cost) },
  ];
  return <DataTable label={`By ${label.toLowerCase()}`} rows={rows} getKey={(r) => r.key ?? ""} columns={columns} emptyTitle="No messages." data-testid={`wa-by-${label.toLowerCase()}`} />;
}

/** The month's totals, the cap (with its form) and the three breakdowns. Cost is at the per-message rates entered on the Rates tab. */
export function UsagePanel({ month, onMonth }: { month: string; onMonth: (m: string) => void }) {
  const months = recentMonths(12);
  const summary = useWhatsAppSummary(month);
  const d = summary.data;
  const names: Record<string, string> = Object.fromEntries((d?.categories ?? []).map((c) => [c.code ?? "", c.label ?? ""]));
  if (summary.isError) return <Callout tone="critical">{problemMessage(summary.error, "Couldn’t load the usage.")}</Callout>;
  return (
    <div className="flex flex-col gap-4" data-testid="wa-usage">
      <div className="max-w-xs">
        <Field label="Month"><Select value={month || d?.month || months[0] || ""} onValueChange={onMonth} options={months.map((m) => ({ value: m, label: m }))} data-testid="wa-month" /></Field>
      </div>
      {d && !d.providerOn && <Callout tone="warning" data-testid="wa-provider-off">WhatsApp is not switched on for this system, so no message is sent yet.</Callout>}
      {d?.ratesMissing && <Callout tone="info" data-testid="wa-rates-missing">Messages were sent without a rate for their category, so their cost shows 0. Enter your provider&rsquo;s per-message rates on the Rates tab.</Callout>}
      {d && (
        <>
          <dl className="grid grid-cols-2 gap-3 md:grid-cols-5" data-testid="wa-summary">
            {[["Messages", String(d.messages)], ["Sent", String(d.sent)], ["Failed", String(d.failed)], ["Stopped by the cap", String(d.blocked)], ["Cost", formatMoney(d.cost)]].map(([label, value]) => (
              <Card key={label} className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">{label}</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{value}</dd></Card>
            ))}
          </dl>
          <CapCard key={`${d.cap?.cap?.version ?? "none"}`} cap={d.cap} canManage={d.canManage ?? false} />
          <div className="grid gap-4 lg:grid-cols-2">
            <div className="flex flex-col gap-2"><h2 className="text-[13px] font-medium text-ink">By Meta category</h2>{totalsTable("Category", d.byCategory ?? [], names)}</div>
            <div className="flex flex-col gap-2"><h2 className="text-[13px] font-medium text-ink">By branch</h2>{totalsTable("Branch", d.byBranch ?? [])}</div>
            <div className="flex flex-col gap-2 lg:col-span-2"><h2 className="text-[13px] font-medium text-ink">By template</h2>{totalsTable("Template", d.byTemplate ?? [])}</div>
          </div>
        </>
      )}
    </div>
  );
}

function CapCard({ cap, canManage }: { cap: NonNullable<ReturnType<typeof useWhatsAppSummary>["data"]>["cap"]; canManage: boolean }) {
  const save = useSetCap();
  const [messages, setMessages] = useState(String(cap?.cap?.monthlyMessages ?? 0));
  const [cost, setCost] = useState(cap?.cap?.monthlyCost ?? "0.00");
  const [alert, setAlert] = useState(String(cap?.cap?.alertPercent ?? 80));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const found: Record<string, string> = {};
    const check = whatsappCapForm.safeParse({ monthlyMessages: messages, monthlyCost: cost, alertPercent: alert });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ version: cap?.cap?.version ?? undefined, body: { monthlyMessages: Number(messages), monthlyCost: cost.trim(), alertPercent: Number(alert) } }, { onSuccess: () => toast.success("Cap saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save the cap.")) });
  };
  const pct = Math.min(100, cap?.percentUsed ?? 0);
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="wa-cap">
      <div className="flex flex-wrap items-center gap-2">
        <h2 className="text-[13px] font-medium text-ink">Monthly cap (this month)</h2>
        <Badge tint={cap?.state === "LIMIT" ? "red" : cap?.state === "ALERT" ? "amber" : "green"}>{STATE_TEXT[cap?.state ?? "NONE"]}</Badge>
      </div>
      <p className="text-[13px] text-ink-2">Used this month: {cap?.usedMessages ?? 0} messages, cost {formatMoney(cap?.usedCost)}{cap?.state !== "NONE" ? ` (${cap?.percentUsed ?? 0}% of the cap)` : ""}.</p>
      {cap?.state !== "NONE" && <div className="h-2 w-full overflow-hidden rounded-xs bg-sunken" role="progressbar" aria-valuenow={pct} aria-valuemin={0} aria-valuemax={100} aria-label="Share of the monthly cap used"><div className="h-full bg-ink" style={{ width: `${pct}%` }} /></div>}
      {error && <Callout tone="critical" data-testid="wa-cap-error">{error}</Callout>}
      {canManage && (
        <div className="grid gap-3 sm:grid-cols-4 sm:items-end">
          <Field label="Messages a month" error={errors.monthlyMessages} hint="0 = no cap"><Input inputMode="numeric" value={messages} onChange={(e) => setMessages(e.target.value)} data-testid="wa-cap-messages" /></Field>
          <Field label="Cost a month" error={errors.monthlyCost} hint="0 = no cap"><Input inputMode="decimal" value={cost} onChange={(e) => setCost(e.target.value)} data-testid="wa-cap-cost" /></Field>
          <Field label="Tell me at (%)" error={errors.alertPercent}><Input inputMode="numeric" value={alert} onChange={(e) => setAlert(e.target.value)} data-testid="wa-cap-alert" /></Field>
          <div><Button onClick={submit} loading={save.isPending} data-testid="wa-cap-save">Save cap</Button></div>
        </div>
      )}
    </Card>
  );
}
