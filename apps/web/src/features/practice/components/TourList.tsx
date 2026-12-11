"use client";

import type { PracticeStepView } from "@meno/api-client";
import { Badge, Button, Icon, formatDate } from "@meno/ui";
import { canMarkDone, tourState, tourStateText, type PracticeStatus } from "../utils";

type TourListProps = {
  steps: readonly PracticeStepView[];
  status: PracticeStatus;
  canManage: boolean;
  /** The step code being marked done right now. */
  pendingCode?: string;
  onMarkDone: (code: string) => void;
};

/** The guided tour as an ordered list. Each step says in words whether it can be done; none can until its module exists. */
export function TourList({ steps, status, canManage, pendingCode, onMarkDone }: TourListProps) {
  return (
    <ol className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="tour-list">
      {steps.map((s, index) => {
        const state = tourState(s);
        return (
          <li key={s.code} className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center sm:gap-3" data-testid="tour-step" data-state={state}>
            <span className="hidden size-6 shrink-0 items-center justify-center rounded-full text-[12px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line)] sm:flex" aria-hidden>
              {index + 1}
            </span>
            <div className="min-w-0 flex-1">
              <p className="flex flex-wrap items-center gap-2 text-[14px] font-medium text-ink">
                <span className="sm:hidden">{index + 1}.</span>
                {s.title}
                <Badge tint={state === "done" ? "green" : state === "ready" ? "blue" : "slate"}>
                  {state === "done" ? <Icon name="check" /> : state === "blocked" ? <Icon name="lock" /> : null}
                  {state === "done" ? "Done" : state === "ready" ? "Ready" : "Not available yet"}
                </Badge>
              </p>
              <p className="text-[13px] text-ink-2">{s.description}</p>
              <p className="text-[12.5px] text-ink-3">
                {tourStateText(s)}
                {state === "done" && s.completedAt ? ` · ${formatDate(s.completedAt)}` : ""}
              </p>
            </div>
            {canMarkDone(s, status, canManage) && (
              <Button variant="outline" size="sm" loading={pendingCode === s.code} onClick={() => onMarkDone(s.code ?? "")} aria-label={`Mark ${s.title} done`}>
                Mark done
              </Button>
            )}
          </li>
        );
      })}
    </ol>
  );
}
