import { describe, expect, it } from "vitest";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { creditText, partyTypeLabel } from "@/features/party/utils";

describe("supplier list helpers", () => {
  it("reuses the shared search rule (2+ letters, like PARTY_SEARCH_TOO_SHORT)", () => {
    expect(MIN_SEARCH).toBe(2);
    expect(searchTerm("s")).toBeUndefined();
    expect(searchTerm("  sam  ple ")).toBe("sam ple");
  });

  it("words the credit days, and shows nothing when none is recorded", () => {
    expect(creditText({ creditDays: 30 })).toBe("30 days credit");
    expect(creditText({ creditDays: 1 })).toBe("1 day credit");
    expect(creditText({ creditDays: 0 })).toBe("0 days credit");
    expect(creditText({})).toBe("");
  });
});

describe("customer list helpers", () => {
  it("words the party type in plain language", () => {
    expect(partyTypeLabel("RETAILER")).toBe("Retailer");
    expect(partyTypeLabel("CUSTOMER")).toBe("Customer");
  });
});
