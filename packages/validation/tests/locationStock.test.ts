import { describe, expect, it } from "vitest";
import { locationMoveForm, NOT_ASSIGNED } from "../src";

const ok = { batchId: "b1", from: NOT_ASSIGNED, to: "w1", qty: "2.5", note: "" };

describe("locationMoveForm", () => {
  it("accepts a valid move", () => expect(locationMoveForm.safeParse(ok).success).toBe(true));
  it.each(["0", "0.0000", "-1", "abc", "1.23456", "", "1,5"])("refuses quantity %j", (qty) => expect(locationMoveForm.safeParse({ ...ok, qty }).success).toBe(false));
  it("refuses the same location at both ends", () => {
    const r = locationMoveForm.safeParse({ ...ok, to: NOT_ASSIGNED });
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.path).toEqual(["to"]);
  });
  it("needs a batch and both locations", () => {
    expect(locationMoveForm.safeParse({ ...ok, batchId: "" }).success).toBe(false);
    expect(locationMoveForm.safeParse({ ...ok, from: "" }).success).toBe(false);
    expect(locationMoveForm.safeParse({ ...ok, to: "" }).success).toBe(false);
  });
  it("takes an optional note of 3 to 200 characters", () => {
    expect(locationMoveForm.safeParse({ ...ok, note: "ab" }).success).toBe(false);
    expect(locationMoveForm.safeParse({ ...ok, note: "to cold room" }).success).toBe(true);
    expect(locationMoveForm.safeParse({ ...ok, note: "x".repeat(201) }).success).toBe(false);
  });
});
