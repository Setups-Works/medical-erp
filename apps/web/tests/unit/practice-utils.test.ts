import { describe, expect, it } from "vitest";
import type { PracticeStepView, PracticeView } from "@meno/api-client";
import { canMarkDone, doneCount, orderedSteps, practiceStatus, tourState, tourStateText } from "@/features/practice/utils";

const step = (over: Partial<PracticeStepView>): PracticeStepView => ({ code: "BILL", sortOrder: 2, title: "Bill", description: "", needsFeature: "billing", available: false, completed: false, ...over });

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

describe("canMarkDone", () => {
  const ready = step({ available: true });
  it("needs a ready step, an active session and the manage permission", () => {
    expect(canMarkDone(ready, "ACTIVE", true)).toBe(true);
    expect(canMarkDone(ready, "ACTIVE", false)).toBe(false);
    expect(canMarkDone(ready, "ENDED", true)).toBe(false);
    expect(canMarkDone(ready, "NOT_STARTED", true)).toBe(false);
    expect(canMarkDone(step({}), "ACTIVE", true)).toBe(false);
    expect(canMarkDone(step({ available: true, completed: true }), "ACTIVE", true)).toBe(false);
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
