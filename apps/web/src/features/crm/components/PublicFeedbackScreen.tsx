"use client";

import { useState } from "react";
import { useSearchParams } from "next/navigation";
import { Button, Callout, Card, Field, Skeleton, Textarea, formatDate } from "@marunthagam/ui";
import { feedbackAnswerForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { usePublicFeedbackForm, useSendFeedback } from "../feedbackQueries";

/** What a customer sees after tapping the link on their bill: the shop, the bill, one rating and an optional comment. No sign-in. */
export function PublicFeedbackScreen() {
  const token = useSearchParams().get("t") ?? "";
  const form = usePublicFeedbackForm(token);
  const send = useSendFeedback(token);
  const [rating, setRating] = useState<number | null>(null);
  const [comment, setComment] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const submit = () => {
    const check = feedbackAnswerForm.safeParse({ rating: rating ?? undefined, comment });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    send.mutate({ rating: rating ?? 0, comment: comment.trim() || undefined });
  };
  const d = form.data;
  return (
    <main className="mx-auto flex min-h-dvh max-w-md flex-col justify-center gap-4 p-4">
      {token === "" ? <Callout tone="warning">This link isn&rsquo;t complete.</Callout>
        : form.isError ? <Callout tone="warning" data-testid="fbp-error">{problemMessage(form.error, "This link isn’t valid.")}</Callout>
        : !d ? <Skeleton className="h-64" /> : (
          <Card className="flex flex-col gap-4 p-5" data-testid="fbp-card">
            <div>
              <h1 className="text-[18px] font-medium text-ink">{d.businessName}</h1>
              <p className="text-[13px] text-ink-3">Bill {d.billNo} · {d.billDate ? formatDate(d.billDate) : ""}</p>
            </div>
            {d.submitted ? <Callout tone="success" data-testid="fbp-thanks">Thank you. Your feedback has reached the shop.</Callout> : (
              <>
                {send.isError && <Callout tone="critical">{problemMessage(send.error, "Couldn’t send. Try again.")}</Callout>}
                <fieldset className="flex flex-col gap-2">
                  <legend className="mb-1 text-[14px] text-ink">{d.question}</legend>
                  <div className="flex gap-2">
                    {[1, 2, 3, 4, 5].map((n) => (
                      <Button key={n} variant={rating === n ? "default" : "outline"} aria-pressed={rating === n} aria-label={`${n} of 5`} onClick={() => setRating(n)} data-testid={`fbp-rate-${n}`}>{n}★</Button>
                    ))}
                  </div>
                  {errors.rating && <p role="alert" className="text-[12.5px] text-critical">{errors.rating}</p>}
                </fieldset>
                <Field label="Anything to tell us? (optional)" hint="Please leave out health details." error={errors.comment}><Textarea rows={4} value={comment} onChange={(e) => setComment(e.target.value)} data-testid="fbp-comment" /></Field>
                <Button onClick={submit} loading={send.isPending} data-testid="fbp-send">Send feedback</Button>
              </>
            )}
          </Card>
        )}
    </main>
  );
}
