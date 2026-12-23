import { describe, expect, it } from "vitest";
import { keys } from "@/lib/query/keys";

describe("party balances query key", () => {
  it("differs per list, search, date, overdue filter and page so lists never mix", () => {
    const base = keys.party.balances("customers", "", "", false, 0);
    expect(keys.party.balances("suppliers", "", "", false, 0)).not.toEqual(base);
    expect(keys.party.balances("customers", "ra", "", false, 0)).not.toEqual(base);
    expect(keys.party.balances("customers", "", "2026-12-01", false, 0)).not.toEqual(base);
    expect(keys.party.balances("customers", "", "", true, 0)).not.toEqual(base);
    expect(keys.party.balances("customers", "", "", false, 1)).not.toEqual(base);
  });
});
