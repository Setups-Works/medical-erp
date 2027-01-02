import { expect, test } from "vitest";
import { approvalStatus, approvalValue, approvalWords } from "../src/approvals";

test.each([
  ["PURCHASE", "184500.00", "₹1,84,500.00"],
  ["CREDIT_OVERRIDE", "75000.00", "₹75,000.00"],
  ["DISCOUNT", "12.50", "12.5%"],
  ["STOCK_ADJUSTMENT", "6.00", "6 units"],
  ["STOCK_ADJUSTMENT", "1.00", "1 unit"],
  ["SETTING_TAX", "0.00", ""],
  ["EXPORT", "0.00", ""],
  ["PURCHASE", undefined, ""],
])("the value of %s %s is %s", (type, amount, shown) => expect(approvalValue({ type, amount })).toBe(shown));

test("leaves out the amount that stands beside the words", () => {
  expect(approvalWords({ summary: "Purchase order PO/0001 to Sample Pharma, ₹184500.00" })).toBe("Purchase order PO/0001 to Sample Pharma");
  expect(approvalWords({ summary: "Sales return SR/0001 without a bill, ₹1,250.00" })).toBe("Sales return SR/0001 without a bill");
  expect(approvalWords({ summary: "Price of a strip set to ₹20 from Monday" })).toBe("Price of a strip set to ₹20 from Monday");
});

test("a status in words, and one it does not know as it is", () => {
  expect(approvalStatus("CANCELLED")).toEqual({ label: "Withdrawn", tint: "slate" });
  expect(approvalStatus("LATER")).toEqual({ label: "LATER", tint: "slate" });
});
