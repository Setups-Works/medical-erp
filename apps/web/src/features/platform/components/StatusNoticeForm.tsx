"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { StatusNotice } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Field, Input, Select, Textarea, isoDateInZone, zonedParts } from "@marunthagam/ui";
import { statusNotice, type StatusNoticeForm as Values, type StatusNoticeValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { IMPACT, KIND } from "@/features/status/labels";
import { STATUS_ZONE, useCreateStatusNotice, useUpdateStatusNotice } from "../statusQueries";

const nowParts = () => zonedParts(new Date().toISOString(), STATUS_ZONE);

/** Record an incident, plan maintenance, or change or publish one. Maintenance is published only with the notice period (the API checks it). */
export function StatusNoticeForm({ notice, leadHours, onDone }: { notice?: StatusNotice; leadHours: number; onDone: () => void }) {
  const create = useCreateStatusNotice();
  const update = useUpdateStatusNotice();
  const [formError, setFormError] = useState<string | null>(null);
  const start = notice ? zonedParts(notice.startsAt, STATUS_ZONE) : nowParts();
  const end = zonedParts(notice?.endsAt, STATUS_ZONE);
  const form = useForm<Values, unknown, StatusNoticeValues>({
    resolver: zodResolver(statusNotice),
    defaultValues: {
      kind: (notice?.kind as Values["kind"]) ?? "INCIDENT",
      title: notice?.title ?? "",
      impact: (notice?.impact as Values["impact"]) ?? "MINOR",
      startDate: start.date,
      startTime: start.time,
      endDate: end.date,
      endTime: end.time,
      published: notice?.published ?? false,
      message: "",
      isNew: !notice,
    },
  });
  const { errors, isSubmitting } = form.formState;
  const kind = form.watch("kind");
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (notice?.id) await update.mutateAsync({ id: notice.id, version: notice.version ?? 0, values: v });
      else await create.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(
        applyApiError(e, form.setError, {
          STATUS_KIND_UNKNOWN: "kind",
          STATUS_IMPACT_UNKNOWN: "impact",
          STATUS_SCHEDULE_REQUIRED: "startDate",
          STATUS_SCHEDULE_ORDER: "endDate",
          STATUS_DATE_FUTURE: "startDate",
          STATUS_NOTICE_TOO_SHORT: "startDate",
        }),
      );
    }
  });
  const kindOptions = Object.entries(KIND).map(([value, label]) => ({ value, label }));
  const impactOptions = Object.entries(IMPACT).map(([value, label]) => ({ value, label }));
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="notice-form">
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Kind" error={errors.kind?.message} required>
          <Controller control={form.control} name="kind" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={kindOptions} disabled={!!notice} data-testid="notice-kind" />} />
        </Field>
        <Field label="Impact" error={errors.impact?.message} required>
          <Controller control={form.control} name="impact" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={impactOptions} data-testid="notice-impact" />} />
        </Field>
        <Field label="Title" error={errors.title?.message} required>
          <Input autoComplete="off" data-testid="notice-title" {...form.register("title")} />
        </Field>
      </div>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={kind === "MAINTENANCE" ? "Starts on" : "Started on"} hint="India time." error={errors.startDate?.message} required>
          <Controller control={form.control} name="startDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={kind === "MAINTENANCE" ? isoDateInZone(STATUS_ZONE) : undefined} max={kind === "INCIDENT" ? isoDateInZone(STATUS_ZONE) : undefined} placeholder="Pick a date" />} />
        </Field>
        <Field label="At" error={errors.startTime?.message} required>
          <Input inputMode="numeric" placeholder="HH:mm, 24 hour" autoComplete="off" data-testid="notice-start-time" {...form.register("startTime")} />
        </Field>
      </div>
      {kind === "MAINTENANCE" && (
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Ends on" hint={`Publish at least ${leadHours} hours before it starts.`} error={errors.endDate?.message} required>
            <Controller control={form.control} name="endDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
          </Field>
          <Field label="At" error={errors.endTime?.message} required>
            <Input inputMode="numeric" placeholder="HH:mm, 24 hour" autoComplete="off" data-testid="notice-end-time" {...form.register("endTime")} />
          </Field>
        </div>
      )}
      {!notice && (
        <Field label="What is happening" hint="Plain words for customers. More can be added as updates." error={errors.message?.message} required>
          <Textarea rows={3} data-testid="notice-message" {...form.register("message")} />
        </Field>
      )}
      <label className="flex items-center gap-2 text-[13.5px] text-ink">
        <Checkbox data-testid="notice-published" {...form.register("published")} />
        Show on the public status page
      </label>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="notice-save">{notice ? "Save" : kind === "MAINTENANCE" ? "Plan maintenance" : "Record incident"}</Button>
        <Button type="button" variant="ghost" onClick={onDone}>Cancel</Button>
      </div>
    </form>
  );
}
