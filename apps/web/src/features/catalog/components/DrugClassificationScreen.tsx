"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type DrugSchedule } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Field, Input, PageHeader, Select, Skeleton, Textarea } from "@marunthagam/ui";
import { scheduleRuleForm, type ScheduleRuleForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useDrugSchedules, useUpdateDrugSchedule } from "../queries";
import { formToScheduleRequest, scheduleRuleText, scheduleToForm } from "../utils";

const CHOICES = [
  { value: "UNSET", label: "Not confirmed yet" },
  { value: "YES", label: "Yes" },
  { value: "NO", label: "No" },
];

/**
 * Drug classification (/masters/schedules, CAT-03): the drug schedules and the rules the pharmacy has recorded for each
 * (prescription required, register required, how long records are kept, and where the rule comes from). Marunthagam ships no
 * statutory values: every rule starts as "not confirmed yet", and nothing here blocks a sale yet. Needs
 * catalog.schedule.manage (owner, pharmacist); the API checks every call. A medicine's schedule is set in Edit medicine.
 */
export function DrugClassificationScreen() {
  const permissions = usePermissions();
  const schedules = useDrugSchedules();
  const [editing, setEditing] = useState<string | null>(null);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.schedule.manage");
  const header = <PageHeader eyebrow="Masters" title="Drug classification" description="The drug schedules and the rules your pharmacy has confirmed for each." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see drug classification. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {header}
      <Callout tone="info">
        Marunthagam doesn&rsquo;t come with the legal rules for each schedule. Record what your pharmacist has confirmed, and where it comes from. Nothing here blocks or changes a sale yet.
      </Callout>

      {schedules.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void schedules.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(schedules.error, "Couldn't load the drug schedules.")}
        </Callout>
      ) : schedules.isPending ? (
        <Skeleton className="h-64" />
      ) : (
        <>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="schedule-list">
            {(schedules.data.items ?? []).map((s) => (
              <li key={s.code} className="px-4 py-3">
                {editing === s.code ? <ScheduleForm schedule={s} onDone={() => setEditing(null)} /> : <ScheduleRow schedule={s} onEdit={() => setEditing(s.code ?? null)} />}
              </li>
            ))}
          </ul>
          {(schedules.data.unclassifiedItemCount ?? 0) > 0 && (
            <Card className="text-[13px] text-ink-2" data-testid="unclassified">
              {schedules.data.unclassifiedItemCount === 1 ? "1 medicine has" : `${schedules.data.unclassifiedItemCount} medicines have`} no schedule yet. A pharmacist sets it in{" "}
              <Link href="/masters/items/" className="underline underline-offset-2 hover:text-ink">
                Medicines
              </Link>
              .
            </Card>
          )}
        </>
      )}
    </div>
  );
}

function ScheduleRow({ schedule, onEdit }: { schedule: DrugSchedule; onEdit: () => void }) {
  const confirmed = schedule.version !== 0;
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-1">
      <span className="min-w-0">
        <span className="flex flex-wrap items-center gap-2">
          <span className="text-[13.5px] font-medium text-ink">{schedule.label}</span>
          <Badge tint="slate">{schedule.code}</Badge>
        </span>
        <span className={confirmed ? "block text-[12.5px] text-ink-2" : "block text-[12.5px] text-ink-3"}>{scheduleRuleText(schedule)}</span>
        {schedule.source && <span className="block truncate text-[12px] text-ink-4">Source: {schedule.source}</span>}
      </span>
      <span className="ml-auto flex items-center gap-3">
        <span className="text-[12.5px] tabular-nums text-ink-3">{schedule.itemCount === 1 ? "1 medicine" : `${schedule.itemCount ?? 0} medicines`}</span>
        <Button variant="ghost" size="sm" onClick={onEdit} aria-label={`Edit ${schedule.label}`}>
          Edit
        </Button>
      </span>
    </div>
  );
}

/** The rules of one schedule: three answers and a source. Esc closes; a version conflict asks for a reload. */
function ScheduleForm({ schedule, onDone }: { schedule: DrugSchedule; onDone: () => void }) {
  const update = useUpdateDrugSchedule();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ScheduleRuleForm>({ resolver: zodResolver(scheduleRuleForm), defaultValues: scheduleToForm(schedule) });
  const { errors, isSubmitting } = form.formState;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented && !document.querySelector("[role=listbox]")) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ code: schedule.code ?? "", body: formToScheduleRequest(v), version: schedule.version ?? 0 });
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this schedule. The list has been refreshed; close this form and try again.");
        return;
      }
      setFormError(applyApiError(e, form.setError, {}));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="schedule-form">
      <p className="text-[13.5px] font-medium text-ink">{schedule.label}</p>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 md:grid-cols-3">
        <Field label="Prescription required" error={errors.rxRequired?.message}>
          <Controller control={form.control} name="rxRequired" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={CHOICES} />} />
        </Field>
        <Field label="Register required" error={errors.registerRequired?.message}>
          <Controller control={form.control} name="registerRequired" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={CHOICES} />} />
        </Field>
        <Field label="Keep records (years)" error={errors.retentionYears?.message} hint="Leave blank until confirmed." optional>
          <Input inputMode="numeric" autoComplete="off" className="font-mono" {...form.register("retentionYears")} />
        </Field>
        <Field label="Where the rule comes from" error={errors.source?.message} hint="For example: confirmed by the pharmacist on 01-12-2026." optional className="md:col-span-3">
          <Textarea rows={2} {...form.register("source")} />
        </Field>
      </div>
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          Save
        </Button>
      </div>
    </form>
  );
}
