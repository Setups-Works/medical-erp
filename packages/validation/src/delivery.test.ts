import { describe, expect, it } from "vitest";
import { deliveryOrderForm } from "./delivery";

describe("deliveryOrderForm", () => {
  const base = { billNo: "", customerName: "A", phone: "9876543210", address: "1 Road", amount: "", cashOnDelivery: true, pincode: "" };
  it("needs a bill number or an amount", () => {
    expect(deliveryOrderForm.safeParse(base).success).toBe(false);
    expect(deliveryOrderForm.safeParse({ ...base, amount: "120.50" }).success).toBe(true);
    expect(deliveryOrderForm.safeParse({ ...base, billNo: "INV/1" }).success).toBe(true);
    expect(deliveryOrderForm.safeParse({ ...base, amount: "10", phone: "12345" }).success).toBe(false);
  });
});
