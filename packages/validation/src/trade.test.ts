import { describe, expect, it } from "vitest";
import { distributorOrderForm, inviteRetailerForm, isTradeQty, joinDistributorForm, withdrawOrderForm } from "./trade";

describe("online ordering forms", () => {
  it("takes a code with or without dashes and spaces, 12 characters", () => {
    for (const code of ["K7QM-2XRA-9TBD", "k7qm2xra9tbd", " K7QM 2XRA 9TBD "]) expect(joinDistributorForm.safeParse({ code, supplierId: "s" }).success).toBe(true);
    expect(joinDistributorForm.safeParse({ code: "K7QM-2XRA", supplierId: "s" }).success).toBe(false);
    expect(joinDistributorForm.safeParse({ code: "K7QM-2XRA-9TBD", supplierId: "" }).success).toBe(false);
  });

  it("needs a customer and a branch to invite", () => {
    expect(inviteRetailerForm.safeParse({ customerId: "c", branchId: "b", showStockQty: false }).success).toBe(true);
    expect(inviteRetailerForm.safeParse({ customerId: "", branchId: "b", showStockQty: false }).success).toBe(false);
  });

  it("checks quantities as the API does", () => {
    for (const ok of ["1", "0.5", "99999.999"]) expect(isTradeQty(ok)).toBe(true);
    for (const bad of ["0", "0.000", "", "-1", "100000", "1.2345", "abc"]) expect(isTradeQty(bad)).toBe(false);
  });

  it("needs a line, and a reason to withdraw", () => {
    const order = { branchId: "b", expectedDate: "", notes: "", lines: [{ distributorItemId: "i", qty: "10" }] };
    expect(distributorOrderForm.safeParse(order).success).toBe(true);
    expect(distributorOrderForm.safeParse({ ...order, lines: [] }).success).toBe(false);
    expect(withdrawOrderForm.safeParse({ reason: "  " }).success).toBe(false);
  });
});
