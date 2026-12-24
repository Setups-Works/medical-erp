"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { ExportSchedule } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { exportScheduleForm, splitRecipients } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useCreateSchedule, useExportOptions, useUpdateSchedule, type ScheduleBody } from "../queries";
import { WEEKDAYS } from "../utils";

/** New or changed schedule. The report can't be changed on an existing schedule (make a new one); restricted data isn't offered, because an email leaves without a second pair of eyes. */
export function ScheduleSheet({ schedule, onClose }: { schedule: ExportSchedule | null; onClose: () => void }) {
  const options = useExportOptions();
  const create = useCreateSchedule();
  const update = useUpdateSchedule();
  const o = options.data;
  const restricted = new Set((o?.classes ?? []).filter((c) => c.approvalRequired).map((c) => c.code));
  const sources = (o?.sources ?? []).filter((s) => s.allowed && !restricted.has(s.dataClass ?? "") && (!schedule || s.code === schedule.sourceCode));
  const [id] = useState(() => schedule?.id ?? crypto.randomUUID());
  const [name, setName] = useState(schedule?.name ?? "");
  const [sourceCode, setSource] = useState(schedule?.sourceCode ?? "");
  const [format, setFormat] = useState(schedule?.format ?? "XLSX");
  const [period, setPeriod] = useState(schedule?.period ?? "WEEK");
  const [frequency, setFrequency] = useState(schedule?.frequency ?? "WEEKLY");
  const [runDay, setRunDay] = useState(schedule?.runDay ? String(schedule.runDay) : "1");
  const [runHour, setRunHour] = useState(String(schedule?.runHour ?? 7));
  const [q, setQ] = useState(schedule?.filters?.q ?? "");
  const [recipients, setRecipients] = useState((schedule?.recipients ?? []).join(", "));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const takesQ = o?.sources?.find((s) => s.code === sourceCode)?.params?.includes("q") ?? false;
  const pending = create.isPending || update.isPending;

  const submit = () => {
    const found: Record<string, string> = {};
    const check = exportScheduleForm.safeParse({ name, sourceCode, format, period, frequency, runDay: frequency === "DAILY" ? "" : runDay, runHour, q, recipients });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    const body: ScheduleBody = { id, name: name.trim(), sourceCode, format, filters: takesQ && q.trim() ? { q: q.trim() } : ({} as Record<string, string>), period, frequency, runDay: frequency === "DAILY" ? undefined : Number(runDay), runHour: Number(runHour), recipients: splitRecipients(recipients), active: schedule?.active ?? true };
    const done = { onSuccess: () => { toast.success(schedule ? "Schedule saved." : "Schedule created."); onClose(); }, onError: (e: unknown) => setError(problemMessage(e, "Couldn’t save the schedule.")) };
    if (schedule) update.mutate({ id, version: schedule.version ?? 0, body }, done);
    else create.mutate(body, done);
  };
  return (
    <FormSheet open title={schedule ? "Change the schedule" : "Email a report on a schedule"} onClose={onClose}>
      <div className="flex flex-col gap-4" data-testid="schedule-form">
        {error && <Callout tone="critical" data-testid="schedule-error">{error}</Callout>}
        <Field label="Name" error={errors.name} required><Input value={name} onChange={(e) => setName(e.target.value)} maxLength={80} data-testid="schedule-name" /></Field>
        <Field label="Report" error={errors.sourceCode} required><Select value={sourceCode} onValueChange={setSource} disabled={Boolean(schedule)} placeholder="Choose a report" options={sources.map((s) => ({ value: s.code ?? "", label: `${s.group}: ${s.label}` }))} data-testid="schedule-source" /></Field>
        <Field label="Format" error={errors.format} required><Select value={format} onValueChange={setFormat} options={(o?.formats ?? []).map((f) => ({ value: f.code ?? "", label: f.label ?? "" }))} /></Field>
        <Field label="Period the report covers" error={errors.period} required><Select value={period} onValueChange={setPeriod} options={(o?.periods ?? []).map((p) => ({ value: p.code ?? "", label: p.label ?? "" }))} /></Field>
        <Field label="How often" error={errors.frequency} required><Select value={frequency} onValueChange={setFrequency} options={(o?.frequencies ?? []).map((p) => ({ value: p.code ?? "", label: p.label ?? "" }))} data-testid="schedule-frequency" /></Field>
        {frequency === "WEEKLY" && <Field label="On" error={errors.runDay} required><Select value={runDay} onValueChange={setRunDay} options={WEEKDAYS.map(([value, label]) => ({ value, label }))} /></Field>}
        {frequency === "MONTHLY" && <Field label="Day of the month" error={errors.runDay} hint="1 to 28" required><Input inputMode="numeric" value={runDay} onChange={(e) => setRunDay(e.target.value)} maxLength={2} /></Field>}
        <Field label="At (India time)" error={errors.runHour} required><Select value={runHour} onValueChange={setRunHour} options={Array.from({ length: 24 }, (_, h) => ({ value: String(h), label: `${String(h).padStart(2, "0")}:00` }))} /></Field>
        {takesQ && <Field label="Search" optional error={errors.q}><Input value={q} onChange={(e) => setQ(e.target.value)} maxLength={100} /></Field>}
        <Field label="Send to" error={errors.recipients} hint="Up to 10 email addresses, separated by commas" required><Input value={recipients} onChange={(e) => setRecipients(e.target.value)} data-testid="schedule-recipients" /></Field>
        <div className="flex justify-end"><Button onClick={submit} loading={pending} data-testid="schedule-save">{schedule ? "Save" : "Create schedule"}</Button></div>
      </div>
    </FormSheet>
  );
}
