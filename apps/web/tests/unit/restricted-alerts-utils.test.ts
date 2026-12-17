import { describe, expect, it } from "vitest";
import { alertChips, filterToQuery } from "@/features/compliance/restrictedAlerts";

describe("restricted alert filters", () => {
  it("leaves out a search that is too short and explains it", () => {
    const r = filterToQuery({ q: "a", schedule: "ALL", onlyBanned: false });
    expect(r.query).toEqual({ onlyBanned: undefined });
    expect(r.searchMessage).toBe("Type at least 2 characters to search.");
  });

  it("tidies the search and sends the schedule and the toggle", () => {
    const r = filterToQuery({ q: "  amox   cap ", schedule: "H", onlyBanned: true });
    expect(r.query).toEqual({ q: "amox cap", schedule: "H", onlyBanned: true });
    expect(r.searchMessage).toBeNull();
  });
});

describe("restricted alert chips", () => {
  it("shows recorded steps and one not-confirmed chip for the rest", () => {
    const chips = alertChips({
      itemId: "x",
      name: "Test",
      restricted: true,
      warnings: [
        { key: "PRESCRIPTION_REQUIRED", status: "REQUIRED", text: "" },
        { key: "REGISTER_REQUIRED", status: "NOT_CONFIRMED", text: "" },
        { key: "RETENTION", status: "NOT_CONFIRMED", text: "" },
      ],
    } as never);
    expect(chips.map((c) => c.label)).toEqual(["Prescription required", "Not confirmed yet: register, record keeping"]);
  });

  it("words the years", () => {
    const chips = alertChips({ warnings: [{ key: "RETENTION", status: "REQUIRED", years: 1, text: "" }] } as never);
    expect(chips[0]?.label).toBe("Keep records 1 year");
  });
});
