"use client";

import { useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Icon, formatDate } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { TourList } from "@/features/practice/components/TourList";
import { useEndPractice, usePractice, useStartPractice } from "@/features/practice/queries";
import { COMPANY_TEXT, STATUS_HELP, STATUS_TITLE, TOUR_ROUTE, doneCount, nextStep, orderedSteps, practiceStatus } from "@/features/practice/utils";
import { enterPractice, leavePractice } from "@/stores/practice";
import { useChecklist, useSkipStep } from "../queries";
import { useGoNext } from "../useGoNext";
import { nextRoute } from "../utils";
import { StepFrame } from "./StepFrame";

const VIEW = "tenancy.practice.view";
const MANAGE = "tenancy.practice.manage";

/**
 * /onboarding/practice (AUT-12): starts a practice company of its own and opens the guided tour in it. Optional.
 * Opening a step reloads the page into the practice company (stores/practice.ts); its bar leads on and back here.
 */
export function PracticeStep() {
  const permissions = usePermissions();
  const mayView = permissions.has(VIEW);
  const practice = usePractice(mayView);
  const checklist = useChecklist();
  const skip = useSkipStep();
  const start = useStartPractice();
  const end = useEndPractice();
  const goNext = useGoNext("PRACTICE");
  const router = useRouter();
  const [confirmEnd, setConfirmEnd] = useState(false);
  const retry = useRef<(() => void) | null>(null);

  const status = practiceStatus(practice.data);
  const steps = orderedSteps(practice.data);
  const counts = doneCount(practice.data);
  const canManage = permissions.has(MANAGE);
  const step = checklist.data?.steps?.find((s) => s.code === "PRACTICE");
  const live = Boolean(checklist.data?.live);
  const canSkip = status === "NOT_STARTED" && step?.status === "TODO" && !live;
  const session = practice.data?.session;
  const inside = Boolean(practice.data?.inside);
  const next = nextStep(practice.data);

  const lastError = start.error ?? end.error ?? skip.error;
  // A 409 means the screen was out of date (the state was just refetched): say it in words, no retry.
  const conflict = isApiError(lastError) && lastError.status === 409;

  function run(action: () => void) {
    retry.current = action;
    action();
  }

  const noAccess = !permissions.isPending && !mayView;

  return (
    <StepFrame
      code="PRACTICE"
      loading={permissions.isPending || (mayView && practice.isPending)}
      loadError={mayView ? practice.error : undefined}
      onRetry={() => void practice.refetch()}
    >
      {noAccess ? (
        <Callout tone="warning">You don&rsquo;t have permission to see practice mode. Ask the business owner if you need it.</Callout>
      ) : (
        <div className="flex flex-col gap-6">
          <Callout tone={status === "ACTIVE" ? "success" : "info"} title={STATUS_TITLE[status]}>
            <span data-testid="practice-status" data-status={status}>
              {STATUS_HELP[status]}
              {session?.startedAt ? ` Started ${formatDate(session.startedAt)}${session.startedByName ? ` by ${session.startedByName}` : ""}.` : ""}
              {status === "ENDED" && session?.endedAt ? ` Ended ${formatDate(session.endedAt)}.` : ""}
            </span>
          </Callout>

          <Callout tone="info" title="Your practice company">
            <span data-testid="practice-company">{COMPANY_TEXT}</span>
          </Callout>

          <div className="flex flex-col gap-2">
            <h2 className="text-[14px] font-medium text-ink">Guided tour</h2>
            <p className="text-[13px] text-ink-3">
              {counts.done} of {counts.total} done. {status === "ACTIVE" ? "Each step ticks itself when you have done it, in any order." : "Start practice to open the steps."}
            </p>
            <TourList steps={steps} status={status} onOpen={enterPractice} />
          </div>

          {lastError && (
            <Callout tone="critical" action={!conflict ? <Button variant="outline" size="sm" onClick={() => retry.current?.()}>Try again</Button> : undefined}>
              {problemMessage(lastError, "Couldn't update practice mode.")}
            </Callout>
          )}

          <div className="flex flex-wrap items-center gap-2 border-t border-line pt-4">
            {inside && (
              <Button variant="outline" onClick={leavePractice}>
                Leave practice
              </Button>
            )}
            {canManage && !inside && status !== "ACTIVE" && (
              <Button variant="outline" loading={start.isPending} disabled={live} onClick={() => run(() => start.mutate())} data-testid="practice-start">
                <Icon name="scan" />
                {status === "ENDED" ? "Start practice again" : "Start practice"}
              </Button>
            )}
            {!inside && status === "ACTIVE" && (
              <Button variant="outline" onClick={() => enterPractice(TOUR_ROUTE[next?.code ?? "BILL"] ?? "/dashboard/")} data-testid="practice-open">
                <Icon name="arrow-right" />
                Open practice company
              </Button>
            )}
            {canManage && !inside && status === "ACTIVE" && (
              <Button variant="ghost" onClick={() => setConfirmEnd(true)} data-testid="practice-end">
                End practice
              </Button>
            )}
            <div className="ml-auto flex items-center gap-2">
              {canSkip && (
                <Button
                  variant="ghost"
                  loading={skip.isPending}
                  onClick={() => run(() => skip.mutate("PRACTICE", { onSuccess: (cl) => router.push(nextRoute(cl, "PRACTICE")) }))}
                  data-testid="practice-skip"
                >
                  Skip for now
                </Button>
              )}
              {status !== "NOT_STARTED" && (
                <Button onClick={() => void goNext()} data-testid="step-save">
                  Continue
                  <Icon name="arrow-right" />
                </Button>
              )}
            </div>
          </div>

          <ConfirmDialog
            open={confirmEnd}
            onOpenChange={setConfirmEnd}
            title="End practice?"
            description="The practice company closes and can't be opened again. Your real business is not touched, and you can start a new one later."
            confirmLabel="End practice"
            pending={end.isPending}
            onConfirm={() => run(() => end.mutate(undefined, { onSettled: () => setConfirmEnd(false) }))}
          />
        </div>
      )}
    </StepFrame>
  );
}
