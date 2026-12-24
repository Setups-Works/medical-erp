import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { cancelChallanFormFor, challanFormFor, deliverChallanForm, dispatchChallanFormFor, lrChallanFormFor } from "@marunthagam/validation";
import { canCancelChallan, canDeliver, canDispatch, canUpdateLr, challanErrorMessage, challanStatus, isNumberSeriesMissing, isStale, statusFromQuery, trimDecimal } from "@/features/delivery-challans/utils";

const problem = (code: string, detail = "raw server text", status = 409) => new ApiError(status, { code, detail });
const line = (qty: string, freeQty = "") => ({ orderLineId: "l1", itemName: "Amoxicillin", qty, freeQty });
const form = (over: Partial<Parameters<ReturnType<typeof challanFormFor>["safeParse"]>[0] & object> = {}) => ({ orderId: "o1", parcels: "2", notes: "", lines: [line("5")], ...over });

describe("delivery challan utils", () => {
  it("maps statuses to labels and only allows the moves the API allows", () => {
    expect(challanStatus("PACKED").label).toBe("Packed");
    expect(challanStatus("DISPATCHED").label).toBe("Dispatched");
    expect(challanStatus("ODD").label).toBe("Odd");
    expect(canDispatch("PACKED") && canCancelChallan("PACKED")).toBe(true);
    expect(canDispatch("DISPATCHED") || canCancelChallan("DISPATCHED")).toBe(false);
    expect(canUpdateLr("DISPATCHED") && canDeliver("DISPATCHED")).toBe(true);
    expect(canUpdateLr("DELIVERED") || canDeliver("CANCELLED")).toBe(false);
  });

  it("reads the status filter from the query", () => {
    expect(statusFromQuery("dispatched")).toBe("DISPATCHED");
    expect(statusFromQuery("nope")).toBeUndefined();
    expect(statusFromQuery(null)).toBeUndefined();
  });

  it("uses friendly wording for known codes and never leaks raw text for others", () => {
    expect(challanErrorMessage(problem("SALES_CHALLAN_NOT_PACKED"), "x")).toMatch(/packed challan/);
    expect(challanErrorMessage(problem("SALES_CHALLAN_QTY_EXCEEDS_ORDER", "Amox: only 4.000 is left to pack on the order."), "x")).toContain("only 4.000");
    expect(challanErrorMessage(problem("SALES_CHALLAN_SOMETHING_NEW"), "Couldn't save.")).toBe("Couldn't save.");
    expect(challanErrorMessage(new Error("boom"), "Couldn't save.")).toBe("Couldn't save.");
  });

  it("knows stale answers and missing numbering", () => {
    expect(isStale(problem("COMMON_VERSION_CONFLICT"))).toBe(true);
    expect(isStale(problem("SALES_CHALLAN_NOT_DISPATCHED"))).toBe(true);
    expect(isStale(problem("SALES_CHALLAN_VEHICLE_INVALID"))).toBe(false);
    expect(isNumberSeriesMissing(problem("TENANCY_NUMBER_SERIES_MISSING"))).toBe(true);
    expect(trimDecimal("10.500")).toBe("10.5");
    expect(trimDecimal("10.000")).toBe("10");
    expect(trimDecimal("10")).toBe("10");
  });
});

describe("delivery challan forms", () => {
  const pack = challanFormFor();
  it("accepts a normal pack form and a partly packed one", () => {
    expect(pack.safeParse(form()).success).toBe(true);
    expect(pack.safeParse(form({ lines: [line("0"), { ...line("2.5"), orderLineId: "l2" }] })).success).toBe(true);
  });
  it("needs an order, 1 to 999 parcels and something to pack", () => {
    expect(pack.safeParse(form({ orderId: "" })).success).toBe(false);
    for (const parcels of ["", "0", "1000", "1.5", "x"]) expect(pack.safeParse(form({ parcels })).success).toBe(false);
    expect(pack.safeParse(form({ lines: [line("0"), line("")] })).success).toBe(false);
    expect(pack.safeParse(form({ lines: [line("0.0001")] })).success).toBe(false);
    expect(pack.safeParse(form({ lines: [line("", "1")] })).success).toBe(false);
    expect(pack.safeParse(form({ notes: "x".repeat(501) })).success).toBe(false);
  });
  it("dispatch fields are optional but the L.R. date needs a number and not before the challan", () => {
    const f = dispatchChallanFormFor("2026-12-21");
    expect(f.safeParse({ transporterId: "", vehicleNo: "", lrNo: "", lrDate: "" }).success).toBe(true);
    expect(f.safeParse({ transporterId: "t", vehicleNo: "TN 09 AB 1234", lrNo: "LR1", lrDate: "2026-12-21" }).success).toBe(true);
    expect(f.safeParse({ transporterId: "", vehicleNo: "a", lrNo: "", lrDate: "" }).success).toBe(false);
    expect(f.safeParse({ transporterId: "", vehicleNo: "", lrNo: "", lrDate: "2026-12-22" }).success).toBe(false);
    expect(f.safeParse({ transporterId: "", vehicleNo: "", lrNo: "LR1", lrDate: "2026-12-20" }).success).toBe(false);
  });
  it("L.R., delivery and cancel need their text within the limits", () => {
    const lr = lrChallanFormFor("2026-12-21");
    expect(lr.safeParse({ lrNo: "LR-1", lrDate: "" }).success).toBe(true);
    expect(lr.safeParse({ lrNo: "  ", lrDate: "" }).success).toBe(false);
    expect(lr.safeParse({ lrNo: "x".repeat(31), lrDate: "" }).success).toBe(false);
    expect(deliverChallanForm.safeParse({ receivedBy: "Ravi" }).success).toBe(true);
    expect(deliverChallanForm.safeParse({ receivedBy: " " }).success).toBe(false);
    const cancel = cancelChallanFormFor(20);
    expect(cancel.safeParse({ reason: "Postponed" }).success).toBe(true);
    expect(cancel.safeParse({ reason: "x".repeat(21) }).success).toBe(false);
  });
});
