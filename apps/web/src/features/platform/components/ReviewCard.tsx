"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { SecurityCheck, SecurityReviewSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input, Select, Skeleton } from "@marunthagam/ui";
import { checkEdit, type CheckEdit, type CheckEditForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { formatDateTime } from "@/features/reports/utils";
import { useSecurityReview, useSetCheck } from "../securityQueries";
import { CHECK_RESULT, toOptions } from "./SecurityPart";

function CheckRow({ reviewId, check: c, canManage }: { reviewId: string; check: SecurityCheck; canManage: boolean }) {
  const set = useSetCheck();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CheckEditForm, unknown, CheckEdit>({ resolver: zodResolver(checkEdit), defaultValues: { result: c.result ?? "PENDING", note: c.note ?? "" } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await set.mutateAsync({ id: reviewId, chapter: c.chapter ?? "", result: v.result, note: v.note });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_CHECK_NOTE_REQUIRED: "note" }));
    }
  });
  return (
    <li className="px-4 py-3" data-testid={`check-${c.chapter}`}>
      <form onSubmit={onSubmit} noValidate className="flex flex-wrap items-start gap-x-3 gap-y-2">
        <p className="min-w-0 flex-1 basis-56 text-[13.5px] text-ink">
          <span className="font-mono">{c.chapter}</span> {c.chapterLabel}
          {c.checkedAt && <span className="block text-[12px] text-ink-3">Checked {formatDateTime(c.checkedAt)}</span>}
        </p>
        <div className="w-[170px]">
          <Controller control={form.control} name="result" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={toOptions(CHECK_RESULT)} disabled={!canManage} aria-label={`Result for ${c.chapter}`} />} />
        </div>
        <div className="min-w-[180px] flex-1 basis-48">
          <Field label="Note" error={errors.note?.message} optional>
            <Input autoComplete="off" disabled={!canManage} data-testid={`check-note-${c.chapter}`} {...form.register("note")} />
          </Field>
        </div>
        {canManage && (
          <Button type="submit" variant="outline" size="sm" disabled={isSubmitting} data-testid={`check-save-${c.chapter}`}>
            Save
          </Button>
        )}
        {formError && <div className="basis-full"><Callout tone="critical">{formError}</Callout></div>}
      </form>
    </li>
  );
}

/** One release's ASVS Level 2 review: a line per chapter, cleared when every chapter passes or does not apply. */
export function ReviewCard({ review: r, canManage }: { review: SecurityReviewSummary; canManage: boolean }) {
  const [open, setOpen] = useState(false);
  const detail = useSecurityReview(r.id ?? "", open);
  return (
    <div className="flex flex-col" data-testid={`review-${r.releaseLabel}`}>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3">
        <p className="min-w-0 flex-1 basis-48 text-[13.5px] text-ink">
          <span className="font-mono font-medium">{r.releaseLabel}</span>
          <span className="block text-[12px] text-ink-3">
            {r.passed} passed · {r.failed} failed · {r.pending} pending
          </span>
        </p>
        <Badge tint={r.cleared ? "green" : r.failed ? "red" : "amber"}>{r.cleared ? "Cleared for release" : r.failed ? "Has failures" : "In review"}</Badge>
        <Button variant="outline" size="sm" onClick={() => setOpen((o) => !o)} aria-expanded={open} data-testid={`review-open-${r.releaseLabel}`}>
          {open ? "Hide chapters" : "Open chapters"}
        </Button>
      </div>
      {open &&
        (detail.isPending ? (
          <Skeleton className="m-4 h-24" />
        ) : (
          <ul className="flex flex-col divide-y divide-line border-t border-line">{(detail.data?.checks ?? []).map((c) => <CheckRow key={`${c.chapter}-${c.result}-${c.checkedAt}`} reviewId={r.id ?? ""} check={c} canManage={canManage} />)}</ul>
        ))}
    </div>
  );
}
