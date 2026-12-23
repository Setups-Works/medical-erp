import { expect, it } from "vitest";
import { taxEstimateForm, taxPaymentForm } from "../src/incomeTax";

it("an estimate needs a scheme and an amount; tax deducted may be empty", () => {
  const ok = (v: object) => taxEstimateForm.safeParse({ scheme: "REGULAR", estimatedTax: "50000", taxDeducted: "", ...v }).success;
  expect([ok({}), ok({ estimatedTax: "0" }), ok({ taxDeducted: "100.50" })]).toEqual([true, true, true]);
  expect([ok({ scheme: "X" }), ok({ estimatedTax: "" }), ok({ estimatedTax: "-1" }), ok({ taxDeducted: "1.234" })]).toEqual([false, false, false, false]);
});

it("a payment needs a date and an amount above 0", () => {
  const ok = (v: object) => taxPaymentForm.safeParse({ paidOn: "2026-06-10", amount: "100", challanNo: "", ...v }).success;
  expect([ok({}), ok({ challanNo: "0123/45-6" })]).toEqual([true, true]);
  expect([ok({ paidOn: "" }), ok({ amount: "0.00" }), ok({ challanNo: "a b" }), ok({ challanNo: "1".repeat(41) })]).toEqual([false, false, false, false]);
});
