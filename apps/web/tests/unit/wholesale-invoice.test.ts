import { describe, expect, it } from "vitest";
import { dispatchForm } from "@marunthagam/validation";

describe("dispatch details form (WHS-16)", () => {
  const empty = { orderNo: "", orderDate: "", lrNo: "", lrDate: "", transporterName: "", vehicleNo: "", cases: "", weightKg: "" };
  it("everything is optional", () => {
    expect(dispatchForm.safeParse(empty).success).toBe(true);
  });
  it("a date needs its number", () => {
    expect(dispatchForm.safeParse({ ...empty, orderDate: "2026-12-01" }).success).toBe(false);
    expect(dispatchForm.safeParse({ ...empty, orderNo: "PO-1", orderDate: "2026-12-01" }).success).toBe(true);
    expect(dispatchForm.safeParse({ ...empty, lrDate: "2026-12-01" }).success).toBe(false);
  });
  it("checks the vehicle, the cases and the weight", () => {
    expect(dispatchForm.safeParse({ ...empty, vehicleNo: "tn 09 ab 1234" }).success).toBe(true);
    expect(dispatchForm.safeParse({ ...empty, vehicleNo: "!!" }).success).toBe(false);
    expect(dispatchForm.safeParse({ ...empty, cases: "0" }).success).toBe(false);
    expect(dispatchForm.safeParse({ ...empty, cases: "12" }).success).toBe(true);
    expect(dispatchForm.safeParse({ ...empty, weightKg: "36.5" }).success).toBe(true);
    expect(dispatchForm.safeParse({ ...empty, weightKg: "1.2345" }).success).toBe(false);
    expect(dispatchForm.safeParse({ ...empty, weightKg: "0" }).success).toBe(false);
  });
});
