import { describe, expect, it } from "vitest";
import { releaseReservationForm, reserveFormFor } from "@marunthagam/validation";

describe("stock reservation forms (INV-17)", () => {
  const schema = reserveFormFor("2026-12-22", 90);
  const ok = { branchId: "b", itemId: "i", qty: "2.5", reference: "", expiresOn: "" };
  it("a quantity is above 0 with up to 4 decimals", () => {
    expect(schema.safeParse(ok).success).toBe(true);
    expect(schema.safeParse({ ...ok, qty: "0" }).success).toBe(false);
    expect(schema.safeParse({ ...ok, qty: "1.23456" }).success).toBe(false);
    expect(schema.safeParse({ ...ok, qty: "-1" }).success).toBe(false);
  });
  it("needs a branch and a medicine", () => {
    expect(schema.safeParse({ ...ok, branchId: "" }).success).toBe(false);
    expect(schema.safeParse({ ...ok, itemId: "" }).success).toBe(false);
  });
  it("the expiry is empty or from today up to the limit", () => {
    expect(schema.safeParse({ ...ok, expiresOn: "2026-12-22" }).success).toBe(true);
    expect(schema.safeParse({ ...ok, expiresOn: "2027-03-22" }).success).toBe(true);
    expect(schema.safeParse({ ...ok, expiresOn: "2026-12-21" }).success).toBe(false);
    expect(schema.safeParse({ ...ok, expiresOn: "2027-03-23" }).success).toBe(false);
  });
  it("a release reason is 3 to 200 characters", () => {
    expect(releaseReservationForm.safeParse({ reason: "no" }).success).toBe(false);
    expect(releaseReservationForm.safeParse({ reason: "Customer cancelled" }).success).toBe(true);
  });
});
