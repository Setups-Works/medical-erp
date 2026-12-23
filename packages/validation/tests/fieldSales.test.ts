import { expect, it } from "vitest";
import { fieldOrderForm, fieldOutcomeForm } from "../src/fieldSales";

it("an order needs a medicine and a quantity", () => {
  const ok = (lines: object[], notes = "") => fieldOrderForm.safeParse({ notes, expectedDate: "", lines }).success;
  expect(ok([{ itemId: "i", qty: "10" }])).toBe(true);
  expect(ok([])).toBe(false);
  expect(ok([{ itemId: "i", qty: "0" }])).toBe(false);
  expect(ok([{ itemId: "i", qty: "1" }], "x".repeat(301))).toBe(false);
});

it("a visit without an order says how it ended", () => {
  expect(fieldOutcomeForm.safeParse({ outcome: "", notes: "" }).error?.issues[0]?.message).toBe("Choose how the visit ended.");
  expect(fieldOutcomeForm.safeParse({ outcome: "SHOP_SHUT", notes: "" }).success).toBe(true);
});
