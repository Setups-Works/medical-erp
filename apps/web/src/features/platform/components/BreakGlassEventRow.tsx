"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { BreakGlassEvent } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input } from "@marunthagam/ui";
import { breakGlassReview, type BreakGlassReviewForm, type BreakGlassReviewValues } from "@marunthagam/validation";
import { formatDateTime } from "@/features/reports/utils";
import { applyApiError } from "@/lib/problem";
import { useReviewBreakGlass } from "../privilegedQueries";

/** One use of the emergency account. Someone else reads what happened and writes down what they checked. */
export function BreakGlassEventRow({ event: e, me, canReview }: { event: BreakGlassEvent; me: string; canReview: boolean }) {
  const review = useReviewBreakGlass();
  const [open, setOpen] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<BreakGlassReviewForm, unknown, BreakGlassReviewValues>({ resolver: zodResolver(breakGlassReview), defaultValues: { note: "" } });
  const { errors, isSubmitting } = form.formState;
  const id = e.id ?? "";
  const reviewed = !!e.reviewedBy;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await review.mutateAsync({ id, version: e.version ?? 0, note: v.note });
      setOpen(false);
    } catch (err) {
      setFormError(applyApiError(err, form.setError, { PRIVILEGED_NOTE_INVALID: "note" }));
    }
  });
  return (
    <div className="flex flex-col gap-2 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{e.staffName}</span>
            <Badge tint={reviewed ? "green" : "red"}>{reviewed ? "Reviewed" : "Not reviewed"}</Badge>
          </p>
          <p className="mt-0.5 text-[12.5px] text-ink-3">{e.reason}</p>
          <p className="mt-0.5 text-[12px] text-ink-3">
            <span className="font-mono">{formatDateTime(e.at)}</span>
            {e.ip ? ` · from ${e.ip}` : ""} · session ended {formatDateTime(e.expiresAt)}
            {reviewed ? ` · reviewed by ${e.reviewedByName}: "${e.reviewNote}"` : ""}
          </p>
        </div>
        {!reviewed && canReview && e.userId !== me && !open && (
          <Button variant="outline" size="sm" onClick={() => setOpen(true)} data-testid={`bg-review-${id}`}>
            Review
          </Button>
        )}
      </div>
      {open && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 sm:max-w-xl" data-testid="bg-review-form">
          <Field label="What you checked" hint="Look at the change log for this time and say what you found." error={errors.note?.message} required>
            <Input autoComplete="off" data-testid="bg-review-note" {...form.register("note")} />
          </Field>
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="flex gap-2">
            <Button type="submit" size="sm" disabled={isSubmitting} data-testid="bg-review-save">
              Mark reviewed
            </Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setOpen(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
    </div>
  );
}
