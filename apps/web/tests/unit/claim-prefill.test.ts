import { describe, expect, it } from "vitest";
import { claimFromBatchHref, parseClaimPrefill, type ClaimPrefill } from "@/features/returns/claimUtils";

const prefill: ClaimPrefill = {
  claimType: "BREAKAGE",
  branchId: "00000000-0000-4000-8000-00000000bb01",
  itemId: "00000000-0000-4000-8000-0000000d0001",
  itemName: "Paracetamol 500 mg Tablet",
  batchNo: "PCM-B2",
  expiryDate: "2027-01-31",
  qty: "5",
  rate: "1.4",
};

const parse = (href: string) => parseClaimPrefill(new URL(href, "http://x").searchParams);

describe("claim prefill from a batch", () => {
  it("round-trips through the address", () => {
    expect(parse(claimFromBatchHref(prefill))).toEqual(prefill);
  });

  it("allows a missing rate and branch", () => {
    const p = { ...prefill, rate: "", branchId: "" };
    expect(parse(claimFromBatchHref(p))).toEqual(p);
  });

  it("rejects anything that does not look right", () => {
    for (const bad of [{ itemId: "nope" }, { expiryDate: "31/01/2027" }, { qty: "0.12345" }, { qty: "" }, { rate: "abc" }, { batchNo: "" }, { itemName: "" }, { branchId: "x" }]) {
      expect(parse(claimFromBatchHref({ ...prefill, ...bad }))).toBeNull();
    }
    expect(parseClaimPrefill(new URLSearchParams())).toBeNull();
  });
});
