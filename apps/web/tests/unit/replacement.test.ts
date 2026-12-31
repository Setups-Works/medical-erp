import { describe, expect, it } from "vitest";
import { replacementCancelFor, replacementQty } from "@marunthagam/validation";
import { replacementStatus } from "@/features/replacements/utils";

describe("replacement quantity", () => {
  it("takes a quantity above 0 with up to 4 decimals", () => {
    for (const ok of ["1", "10", "2.5", "0.0001", "999999999"]) expect(replacementQty().safeParse(ok).success).toBe(true);
    for (const bad of ["", "0", "0.0000", "-1", "1.00001", "abc", "1e3", "1,5"]) expect(replacementQty().safeParse(bad).success).toBe(false);
  });

  it("is limited to what is left, compared exactly and not as floats", () => {
    expect(replacementQty("6").safeParse("6").success).toBe(true);
    expect(replacementQty("6").safeParse("6.0001").success).toBe(false);
    expect(replacementQty("0.3").safeParse("0.1").success).toBe(true);
    expect(replacementQty("0.3").safeParse("0.3001").success).toBe(false);
  });
});

describe("cancelling and status labels", () => {
  it("needs a reason within the limit", () => {
    expect(replacementCancelFor(10).safeParse({ reason: " " }).success).toBe(false);
    expect(replacementCancelFor(10).safeParse({ reason: "x".repeat(11) }).success).toBe(false);
    expect(replacementCancelFor(10).safeParse({ reason: "Credit note" }).success).toBe(false);
    expect(replacementCancelFor(10).safeParse({ reason: "Not needed" }).success).toBe(true);
  });

  it("names every status and tolerates an unknown one", () => {
    expect(replacementStatus("OPEN").label).toBe("Open");
    expect(replacementStatus("FULFILLED").tint).toBe("green");
    expect(replacementStatus("WEIRD").label).toBe("WEIRD");
  });
});
