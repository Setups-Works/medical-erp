import type { PracticeStepView, PracticeView } from "@marunthagam/api-client";

/** Practice mode words (AUT-12). The API sends status, steps and codes; the sentences are the UI's job. */
export const COMPANY_TEXT =
  "A separate company with sample medicines, stock, a supplier and a customer. Its bills say “PRACTICE - NOT A TAX INVOICE” and never reach your reports, GST or stock.";

/** Where each tour step is done. A step the API adds later without a page here is listed but can't be opened. */
export const TOUR_ROUTE: Record<string, string> = {
  PURCHASE: "/purchase/invoices/new/",
  BILL: "/sales/pos/",
  RETURN: "/sales/returns/new/",
  DAY_BOOK: "/finance/day-book/",
};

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
  NOT_STARTED: "Practice is optional. Start it when you want to try Marunthagam before real bills.",
  ACTIVE: "Open a step to do it in the practice company. You can end practice at any time.",
  ENDED: "You can start practice again whenever you like. You get a new practice company.",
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

/** A step opens in the practice company only while practice is on, and again after it is done. */
export function canOpen(step: PracticeStepView, status: PracticeStatus): boolean {
  return status === "ACTIVE" && tourState(step) !== "blocked" && Boolean(TOUR_ROUTE[step.code ?? ""]);
}

/** The first step still to do; undefined when the tour is finished. */
export function nextStep(view: PracticeView | undefined): PracticeStepView | undefined {
  return orderedSteps(view).find((s) => tourState(s) === "ready");
}

/** The step this page finishes just by being open: one the server can't tick by itself. */
export function stepShownBy(view: PracticeView | undefined, pathname: string): string | undefined {
  if (practiceStatus(view) !== "ACTIVE") return undefined;
  return view?.steps?.find((s) => !s.automatic && tourState(s) === "ready" && TOUR_ROUTE[s.code ?? ""] === pathname)?.code;
}

/** Steps in tour order, whatever order the API sent them in. */
export function orderedSteps(view: PracticeView | undefined): PracticeStepView[] {
  return [...(view?.steps ?? [])].sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0));
}

export function doneCount(view: PracticeView | undefined): { done: number; total: number } {
  const steps = view?.steps ?? [];
  return { done: steps.filter((s) => s.completed).length, total: steps.length };
}
