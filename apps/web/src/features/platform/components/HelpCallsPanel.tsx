"use client";

import { useState } from "react";
import { isApiError, type OnboardingHelper, type PlatformHelpCall } from "@marunthagam/api-client";
import { Badge, Button, Callout, Pagination, Segmented, Skeleton, formatDate } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { helpCallWhen, timeOfDay } from "../onboardingLabels";
import { PIPELINE_PAGE_SIZE, useHelpCalls } from "../onboardingQueries";
import { HelpCallForm } from "./HelpCallForm";

/** Set-up calls owners asked for in Set-up help (AUT-14). The next call comes first. */
export function HelpCallsPanel({ helpers, canManage }: { helpers: OnboardingHelper[]; canManage: boolean }) {
  const [show, setShow] = useState("OPEN");
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<PlatformHelpCall | null>(null);
  const calls = useHelpCalls(show === "DONE", page);
  const list = calls.data?.items ?? [];
  // The website can be a version ahead of the server.
  if (isApiError(calls.error) && calls.error.status === 404) return null;

  return (
    <section className="flex flex-col gap-3" aria-labelledby="calls-heading" data-testid="help-calls">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 id="calls-heading" className="text-[15px] font-medium text-ink">Set-up calls</h2>
        <Segmented aria-label="Which calls" value={show} onValueChange={(v) => { setShow(v); setPage(0); }} options={[{ value: "OPEN", label: "To do" }, { value: "DONE", label: "Finished" }]} />
      </div>
      <FormSheet open={open !== null} title={open?.businessName ?? "Set-up call"} onClose={() => setOpen(null)}>
        {open && <HelpCallForm key={open.id} call={open} helpers={helpers} onDone={() => setOpen(null)} />}
      </FormSheet>
      {calls.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void calls.refetch()}>Try again</Button>}>
          {problemMessage(calls.error, "Couldn't load the calls.")}
        </Callout>
      ) : calls.isPending ? (
        <Skeleton className="h-16" />
      ) : list.length === 0 ? (
        <p className="text-[13px] text-ink-3">{show === "DONE" ? "No finished calls yet." : "Nobody is waiting for a call."}</p>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {list.map((c) => (
            <li key={c.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3" data-testid="help-call-row">
              <div className="min-w-0 flex-1 basis-56">
                <p className="flex flex-wrap items-center gap-2">
                  <span className="break-words text-[13.5px] font-medium text-ink">{c.businessName}</span>
                  <Badge tint={c.status === "REQUESTED" ? "amber" : c.status === "SCHEDULED" ? "blue" : "slate"}>{c.status === "REQUESTED" ? "Waiting" : c.status === "SCHEDULED" ? "Arranged" : "Finished"}</Badge>
                </p>
                <p className="font-mono text-[12px] text-ink-3">{c.phone}</p>
              </div>
              <p className="min-w-0 basis-64 text-[12.5px] text-ink-3">
                {c.status === "DONE" ? (c.outcome ?? `Finished ${formatDate(c.closedAt ?? "")}`) : c.scheduledAt ? `${helpCallWhen(c.scheduledAt)} · ${c.helperName}` : `Asked for ${formatDate(c.preferredDate ?? "")}, ${timeOfDay(c.window)}`}
              </p>
              {canManage && c.status !== "DONE" && (
                <Button variant="outline" size="sm" onClick={() => setOpen(c)} aria-label={`Handle the call with ${c.businessName}`} data-testid="help-call-handle">
                  Handle
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={PIPELINE_PAGE_SIZE} totalItems={calls.data?.totalItems ?? 0} totalPages={calls.data?.totalPages ?? 0} onPageChange={setPage} busy={calls.isFetching} noun="calls" />
    </section>
  );
}
