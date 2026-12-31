import { describe, expect, it } from "vitest";
import type { PracticeStepView, PracticeView } from "@marunthagam/api-client";
import { canOpen, doneCount, nextStep, orderedSteps, practiceStatus, stepShownBy, tourState, tourStateText } from "@/features/practice/utils";

const step = (over: Partial<PracticeStepView>): PracticeStepView => ({ code: "BILL", sortOrder: 2, title: "Bill", description: "", needsFeature: "billing", available: false, automatic: true, completed: false, ...over });

describe("tourState", () => {
  it("is blocked while the module is not built", () => {
    expect(tourState(step({}))).toBe("blocked");
    expect(tourStateText(step({}))).toBe("Not available yet: needs billing");
  });

  it("is ready once the module exists, and done wins over everything", () => {
    expect(tourState(step({ available: true }))).toBe("ready");
    expect(tourState(step({ available: true, completed: true }))).toBe("done");
    expect(tourStateText(step({ completed: true }))).toBe("Done");
  });
});

describe("canOpen", () => {
  it("needs an active session, a built step and a page for it; a done step can be opened again", () => {
    expect(canOpen(step({ available: true }), "ACTIVE")).toBe(true);
    expect(canOpen(step({ available: true, completed: true }), "ACTIVE")).toBe(true);
    expect(canOpen(step({ available: true }), "ENDED")).toBe(false);
    expect(canOpen(step({ available: true }), "NOT_STARTED")).toBe(false);
    expect(canOpen(step({}), "ACTIVE")).toBe(false);
    expect(canOpen(step({ available: true, code: "LATER" }), "ACTIVE")).toBe(false);
  });
});

describe("leading through the tour", () => {
  const bill = step({ available: true });
  const dayBook = step({ code: "DAY_BOOK", sortOrder: 4, available: true, automatic: false });
  const view: PracticeView = { status: "ACTIVE", steps: [dayBook, bill] };

  it("names the first step still to do", () => {
    expect(nextStep(view)?.code).toBe("BILL");
    expect(nextStep({ ...view, steps: [{ ...bill, completed: true }, dayBook] })?.code).toBe("DAY_BOOK");
    expect(nextStep({ ...view, steps: [{ ...bill, completed: true }] })).toBeUndefined();
  });

  it("a page finishes only the step the server can't tick, once, while practice is on", () => {
    expect(stepShownBy(view, "/finance/day-book/")).toBe("DAY_BOOK");
    expect(stepShownBy(view, "/sales/pos/")).toBeUndefined();
    expect(stepShownBy({ ...view, status: "ENDED" }, "/finance/day-book/")).toBeUndefined();
    expect(stepShownBy({ ...view, steps: [{ ...dayBook, completed: true }] }, "/finance/day-book/")).toBeUndefined();
  });
});

describe("the tour list", () => {
  const view: PracticeView = { status: "ACTIVE", steps: [step({ code: "B", sortOrder: 2, completed: true }), step({ code: "A", sortOrder: 1 })] };

  it("is put in tour order and counted", () => {
    expect(orderedSteps(view).map((s) => s.code)).toEqual(["A", "B"]);
    expect(doneCount(view)).toEqual({ done: 1, total: 2 });
    expect(doneCount(undefined)).toEqual({ done: 0, total: 0 });
  });

  it("reads the status, defaulting to not started", () => {
    expect(practiceStatus(view)).toBe("ACTIVE");
    expect(practiceStatus(undefined)).toBe("NOT_STARTED");
  });
});
