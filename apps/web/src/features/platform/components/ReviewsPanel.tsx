"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Button, Callout, Field, Input } from "@marunthagam/ui";
import { reviewCreate, type ReviewCreate, type ReviewCreateForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateReview, useSecurityReviews } from "../securityQueries";
import { ReviewCard } from "./ReviewCard";
import { ListState } from "./SecurityPart";

/** OWASP ASVS Level 2 checklist, one review per release (PLT-44). */
export function ReviewsPanel({ canManage }: { canManage: boolean }) {
  const reviews = useSecurityReviews();
  const create = useCreateReview();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ReviewCreateForm, unknown, ReviewCreate>({ resolver: zodResolver(reviewCreate), defaultValues: { releaseLabel: "" } });
  const items = reviews.data?.items ?? [];
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(v);
      form.reset();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_REVIEW_EXISTS: "releaseLabel" }));
    }
  });
  return (
    <div className="flex flex-col gap-3 pt-3">
      <p className="text-[12.5px] text-ink-3">Before a release ships, go through the 14 ASVS chapters. A release is cleared when every chapter passes or does not apply; a failed chapter needs a note.</p>
      {canManage && (
        <form onSubmit={onSubmit} noValidate className="flex flex-wrap items-end gap-3" data-testid="review-form">
          <div className="w-full sm:w-[260px]">
            <Field label="Release" hint="For example 1.4.0." error={form.formState.errors.releaseLabel?.message} required>
              <Input autoComplete="off" spellCheck={false} data-testid="review-label" {...form.register("releaseLabel")} />
            </Field>
          </div>
          <Button type="submit" variant="outline" disabled={form.formState.isSubmitting} data-testid="review-create">
            Start a review
          </Button>
          {formError && <Callout tone="critical">{formError}</Callout>}
        </form>
      )}
      <ListState query={reviews} isEmpty={items.length === 0} emptyTitle="No release has been reviewed yet.">
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="review-list">
          {items.map((r) => (
            <li key={r.id}>
              <ReviewCard review={r} canManage={canManage} />
            </li>
          ))}
        </ul>
      </ListState>
    </div>
  );
}
