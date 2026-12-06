import type { PracticeStepView, PracticeView } from "@meno/api-client";

/**
 * Practice mode words (AUT-12). The API sends status, steps and codes; the sentences are the UI's job.
 * Plain truth first: nothing practice-related exists yet except the session and the tour list.
 */
export const NOT_BUILT_TEXT =
  "The practice company with sample medicines, a supplier and a customer, and practice bills marked “PRACTICE - NOT A TAX INVOICE”, come with billing and purchase (not built yet). Nothing practice-related is added to your real data.";

export type PracticeStatus = "NOT_STARTED" | "ACTIVE" | "ENDED";

export function practiceStatus(view: PracticeView | undefined): PracticeStatus {
  return (view?.status as PracticeStatus | undefined) ?? "NOT_STARTED";
}

export const STATUS_TITLE: Record<PracticeStatus, string> = {
  NOT_STARTED: "Not started",
  ACTIVE: "Practice is on",
  ENDED: "Practice ended",
};

export const STATUS_HELP: Record<PracticeStatus, string> = {
  NOT_STARTED: "Practice is optional. Start it when you want to try MENO before real bills.",
  ACTIVE: "You can end practice at any time. It clears nothing else.",
  ENDED: "You can start practice again whenever you like. It begins a new session.",
};

export type TourState = "done" | "ready" | "blocked";

/** Done wins; otherwise a step is ready only when its module exists. */
export function tourState(step: PracticeStepView): TourState {
  if (step.completed) return "done";
  return step.available ? "ready" : "blocked";
}

/** The state in words (colour is never the only signal). */
export function tourStateText(step: PracticeStepView): string {
  switch (tourState(step)) {
    case "done":
      return "Done";
    case "ready":
      return "Ready to do";
    default:
      return `Not available yet: needs ${step.needsFeature ?? "a later release"}`;
  }
}

/** "Mark done" shows only for a step that is ready, and only while practice is on and the person may manage it. */
export function canMarkDone(step: PracticeStepView, status: PracticeStatus, canManage: boolean): boolean {
  return canManage && status === "ACTIVE" && tourState(step) === "ready";
}

/** Steps in tour order, whatever order the API sent them in. */
export function orderedSteps(view: PracticeView | undefined): PracticeStepView[] {
  return [...(view?.steps ?? [])].sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0));
}

export function doneCount(view: PracticeView | undefined): { done: number; total: number } {
  const steps = view?.steps ?? [];
  return { done: steps.filter((s) => s.completed).length, total: steps.length };
}
