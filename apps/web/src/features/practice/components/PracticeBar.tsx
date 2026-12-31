"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect } from "react";
import { isApiError } from "@marunthagam/api-client";
import { Button, Icon, cn } from "@marunthagam/ui";
import { withSlash } from "@/features/onboarding/utils";
import { leavePractice, usePractising } from "@/stores/practice";
import { useCompletePracticeStep, usePracticeProgress } from "../queries";
import { TOUR_ROUTE, nextStep, orderedSteps, stepShownBy } from "../utils";

/**
 * On top of every page while this tab is in the practice company (AUT-12): says so, leads through the tour and has the
 * way out. A step ticks itself when its document is posted; the day book, which makes none, is ticked when it is open.
 */
export function PracticeBar() {
  const practising = usePractising();
  const pathname = withSlash(usePathname());
  const { data, error } = usePracticeProgress(practising, pathname);
  // Practice was ended elsewhere (another tab, a manager, go-live): the company is closed, so go back to the real business.
  const over = practising && ((isApiError(error) && error.status >= 400 && error.status < 500) || data?.status === "ENDED");
  const { mutate: complete } = useCompletePracticeStep();
  const seen = practising ? stepShownBy(data, pathname) : undefined;

  useEffect(() => {
    if (over) leavePractice();
  }, [over]);

  useEffect(() => {
    if (seen) complete(seen);
  }, [seen, complete]);

  if (!practising) return null;
  const steps = orderedSteps(data);
  const next = nextStep(data);
  return (
    <div role="status" className="flex flex-col gap-1.5 border-b border-line bg-hover px-4 py-2 text-[13px] text-ink-2 print:hidden" data-testid="practice-bar">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5">
        <span className="flex items-center gap-2 font-medium text-ink">
          <Icon name="scan" className="text-ink-3" />
          Practice company
        </span>
        <span>Nothing here is real or reaches your reports.</span>
        <Button variant="outline" size="sm" className="ml-auto" onClick={leavePractice} data-testid="practice-leave">
          Leave practice
        </Button>
      </div>
      {steps.length > 0 && (
        <ol className="flex flex-wrap items-center gap-1.5">
          {steps.map((s, i) => {
            const href = TOUR_ROUTE[s.code ?? ""];
            const here = href === pathname;
            return href ? (
              <li key={s.code}>
                <Link
                  href={href}
                  aria-current={here ? "step" : undefined}
                  data-testid={`practice-step-${s.code}`}
                  data-done={s.completed}
                  className={cn("inline-flex h-7 items-center gap-1.5 rounded-tab px-2 text-[12.5px] text-ink-2 shadow-[inset_0_0_0_1px_var(--line)] hover:text-ink", here && "bg-raised font-medium text-ink")}
                >
                  {s.completed ? <Icon name="check" /> : <span aria-hidden>{i + 1}</span>}
                  {s.title}
                  {s.completed && <span className="sr-only">(done)</span>}
                </Link>
              </li>
            ) : null;
          })}
        </ol>
      )}
      {data && <p className="text-[12.5px] text-ink-3">{next ? next.description : "All four steps are done. Look around, or leave practice when you are ready."}</p>}
    </div>
  );
}
