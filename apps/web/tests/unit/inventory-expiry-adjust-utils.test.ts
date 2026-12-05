import { describe, expect, it } from "vitest";
import {
  actionLabel,
  adjustmentProblem,
  adjustmentStatus,
  branchChoices,
  directionHint,
  exceedsOnHand,
  expiryRowTone,
  expiryStateWords,
  fitsDirection,
  noteOrUndefined,
  qtyUnits,
  windowKeys,
  windowLabel,
  windowNote,
} from "@/features/inventory/utils";

describe("expiry windows", () => {
  it("builds the tabs from the API's windows, then Expired", () => {
    expect(windowKeys([30, 60, 90])).toEqual(["30", "60", "90", "EXPIRED"]);
    expect(windowKeys([45])).toEqual(["45", "EXPIRED"]);
    expect(windowKeys(undefined)).toEqual(["EXPIRED"]);
  });
  it("words a window", () => {
    expect(windowLabel("60")).toBe("Next 60 days");
    expect(windowLabel("EXPIRED")).toBe("Expired");
    expect(windowNote("30")).toContain("within 30 days");
    expect(windowNote("EXPIRED")).toContain("past their expiry date");
  });
  it("words a batch's days left", () => {
    expect(expiryStateWords(-3)).toBe("Expired");
    expect(expiryStateWords(0)).toBe("Expires today");
    expect(expiryStateWords(1)).toBe("Expires in 1 day");
    expect(expiryStateWords(45)).toBe("Expires in 45 days");
    expect(expiryStateWords(undefined)).toBe("No expiry");
    expect(expiryRowTone(-1)).toEqual({ label: "Expired", tint: "red" });
    expect(expiryRowTone(5)?.tint).toBe("amber");
    expect(expiryRowTone(null)).toBeNull();
  });
  it("words the actions", () => {
    expect(actionLabel("RETURN_TO_SUPPLIER")).toBe("Return to supplier");
    expect(actionLabel("NEW_THING")).toBe("New thing");
  });
});

describe("exact quantities", () => {
  it("reads decimal text as whole 1/10000 units", () => {
    expect(qtyUnits("12.5")).toBe(125000n);
    expect(qtyUnits("-3")).toBe(-30000n);
    expect(qtyUnits("0.0001")).toBe(1n);
    expect(qtyUnits("abc")).toBeNull();
    expect(qtyUnits("1.23456")).toBeNull();
    expect(qtyUnits("")).toBeNull();
  });
  it("flags a decrease bigger than what is on hand, without float maths", () => {
    expect(exceedsOnHand("-41", "40.0000")).toBe(true);
    expect(exceedsOnHand("-40", "40.0000")).toBe(false);
    expect(exceedsOnHand("-0.1", "0.3000")).toBe(false);
    expect(exceedsOnHand("-0.3001", "0.3000")).toBe(true);
    expect(exceedsOnHand("5", "1.0000")).toBe(false); // an increase never exceeds
    expect(exceedsOnHand("x", "1.0000")).toBe(false);
  });
  it("checks the sign against the reason's direction", () => {
    expect(fitsDirection("DECREASE", "-2")).toBe(true);
    expect(fitsDirection("DECREASE", "2")).toBe(false);
    expect(fitsDirection("INCREASE", "2")).toBe(true);
    expect(fitsDirection("INCREASE", "-2")).toBe(false);
    expect(fitsDirection("ANY", "-2")).toBe(true);
    expect(fitsDirection("DECREASE", "")).toBe(true);
    expect(fitsDirection(undefined, "3")).toBe(true);
  });
  it("hints the direction in words", () => {
    expect(directionHint("DECREASE")).toContain("negative");
    expect(directionHint("INCREASE")).toContain("positive");
    expect(directionHint("ANY")).toContain("negative number to take stock out");
  });
});

describe("adjustment words", () => {
  it("words each status", () => {
    expect(adjustmentStatus("PENDING_APPROVAL")).toEqual({ label: "Waiting for approval", tint: "amber" });
    expect(adjustmentStatus("APPROVED").label).toBe("Approved");
    expect(adjustmentStatus("REJECTED").tint).toBe("red");
    expect(adjustmentStatus("CANCELLED").label).toBe("Cancelled");
    expect(adjustmentStatus("ON_HOLD").label).toBe("On hold");
  });
  it("maps the API's problem codes to friendly words", () => {
    expect(adjustmentProblem("TENANCY_NUMBER_SERIES_MISSING", "x")).toBe("No adjustment number series is set up for this branch. Ask the owner to add one in Number series.");
    expect(adjustmentProblem("INVENTORY_ADJUSTMENT_SELF_APPROVAL", "x")).toContain("someone else");
    expect(adjustmentProblem("INVENTORY_ADJUSTMENT_NOT_PENDING", "x")).toContain("Reload");
    expect(adjustmentProblem("INVENTORY_FINANCIAL_YEAR_NOT_OPEN", "x")).toContain("financial year");
    // These name the batch in the API's own sentence, so it is passed through.
    expect(adjustmentProblem("INVENTORY_NEGATIVE_NOT_ALLOWED", "Batch PCM-B2 has only 40 on hand.")).toBe("Batch PCM-B2 has only 40 on hand.");
    expect(adjustmentProblem("SOMETHING_ELSE", "x")).toBeUndefined();
  });
});

describe("racks", () => {
  it("merges the branch list with branches that already have racks, by name", () => {
    const merged = branchChoices([{ id: "b2", name: "Zeta" }], [{ branchId: "b1", branchName: "Alpha" }, { branchId: "b2", branchName: "Zeta" }]);
    expect(merged).toEqual([{ id: "b1", name: "Alpha" }, { id: "b2", name: "Zeta" }]);
    expect(branchChoices(undefined, [])).toEqual([]);
  });
  it("sends an empty note as no note", () => {
    expect(noteOrUndefined("  ")).toBeUndefined();
    expect(noteOrUndefined(" top shelf ")).toBe("top shelf");
  });
});
