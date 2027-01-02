import { documentOf, purchaseOrder, salesReturn, stockAdjustment } from "./documents";
import { byWhom, whenOf } from "./words";

test("a purchase order: who, what and how much, as the server says it", () => {
  expect(purchaseOrder({ branchName: "Sample branch", docDate: "2027-01-02", supplier: { name: "Sample Pharma" }, lines: [{ itemName: "Sample tablet", qty: "300.0000", rate: "415.0000", amount: "124500.0000" }] })).toEqual({
    party: "Sample Pharma",
    branch: "Sample branch",
    facts: [["Supplier", "Sample Pharma"], ["Order date", "02 Jan 2027"]],
    lines: [{ title: "Sample tablet", sub: "300 × ₹415.00", value: "₹1,24,500.00" }],
  });
});

test("a return without a bill has no invoice to show", () => {
  expect(salesReturn({ noBill: true, reasonLabel: "Near expiry", lines: [] }).facts).toEqual([["Reason", "Near expiry"]]);
});

test("a stock adjustment says the change, and before and after when they are known", () => {
  const line = { itemName: "Sample tablet", batchNo: "B-77", qtyChange: "-6.0000" };
  expect(stockAdjustment({ lines: [{ ...line, qtyBefore: "40.0000", qtyAfter: "34.0000" }, line] }).lines.map((l) => [l.sub, l.value])).toEqual([["B-77 · 40 → 34", "−6"], ["B-77", "−6"]]);
});

test("which document a request is about", () => {
  expect(documentOf({ type: "PURCHASE", entityId: "po1" })?.id).toBe("po1");
  expect(documentOf({ type: "CREDIT_OVERRIDE", entityId: "x", subjectId: "c1" })?.id).toBe("c1");
  // A server older than the app does not say which customer.
  expect(documentOf({ type: "CREDIT_OVERRIDE", entityId: "x" })).toBeUndefined();
  for (const type of ["DISCOUNT", "SETTING_TAX", "EXPORT"]) expect(documentOf({ type, entityId: "x" })).toBeUndefined();
});

test("today is only a time, in the business's zone", () => {
  const now = new Date("2027-01-02T12:00:00Z");
  expect(whenOf("2027-01-02T03:42:00Z", now)).toBe("9:12 am");
  expect(whenOf("2027-01-01T18:45:00Z", now)).toBe("12:15 am");
  expect(whenOf("2027-01-01T03:42:00Z", now)).toBe("01 Jan 2027");
  expect(byWhom("Asked by", "Test Buyer", undefined, "9:12 am")).toBe("Asked by Test Buyer, 9:12 am");
});
