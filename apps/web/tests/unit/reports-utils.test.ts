import { describe, expect, it } from "vitest";
import { actionTint, changeRows, dayRange, formatValue, humanizeKey, rangeLabel } from "@/features/reports/utils";

describe("audit report utils", () => {
  it("turns local days into an inclusive start and an exclusive end", () => {
    const { from, to } = dayRange("2026-11-01", "2026-11-03");
    expect(new Date(from!).getDate()).toBe(1);
    expect(new Date(from!).getHours()).toBe(0);
    expect(new Date(to!).getDate()).toBe(4);
    expect(new Date(to!).getHours()).toBe(0);
    expect(dayRange("", "")).toEqual({ from: undefined, to: undefined });
  });

  it("names fields the way people read them", () => {
    expect(humanizeKey("legalName")).toBe("Legal name");
    expect(humanizeKey("booksStartDate")).toBe("Books start date");
    expect(humanizeKey("stock.near_expiry_days")).toBe("Stock near expiry days");
    expect(humanizeKey("pan")).toBe("PAN");
    expect(humanizeKey("stateCode")).toBe("State code");
    expect(humanizeKey("pharmacistRegNo")).toBe("Pharmacist reg no");
    expect(humanizeKey("gstin")).toBe("GSTIN");
  });

  it("shows values in words", () => {
    expect(formatValue(null)).toBe("—");
    expect(formatValue("")).toBe("—");
    expect(formatValue(true)).toBe("Yes");
    expect(formatValue(["Pharmacist", "Cashier"])).toBe("Pharmacist, Cashier");
    expect(formatValue([])).toBe("—");
    expect(formatValue({ a: 1 })).toBe('{"a":1}');
    expect(formatValue(12)).toBe("12");
  });

  it("lists every field with whether it changed", () => {
    const rows = changeRows({ roles: ["Pharmacist"], branches: ["Main"] }, { roles: ["Branch manager"], branches: ["Main"] });
    expect(rows).toEqual([
      { key: "roles", label: "Roles", before: "Pharmacist", after: "Branch manager", changed: true },
      { key: "branches", label: "Branches", before: "Main", after: "Main", changed: false },
    ]);
    expect(changeRows(undefined, { name: "Main shop" })[0]).toMatchObject({ before: "", after: "Main shop", changed: true });
    expect(changeRows(null, null)).toEqual([]);
  });

  it("tints removals and sign-ins apart from ordinary changes", () => {
    expect(actionTint("DEACTIVATE")).toBe("red");
    expect(actionTint("SIGN_IN")).toBe("blue");
    expect(actionTint("CREATE")).toBe("green");
    expect(actionTint("UPDATE")).toBe("slate");
    expect(actionTint(undefined)).toBe("slate");
  });

  it("describes the page in view", () => {
    expect(rangeLabel(0, 50, 0)).toBe("No entries");
    expect(rangeLabel(0, 50, 12)).toBe("Showing 1–12 of 12");
    expect(rangeLabel(1, 50, 312)).toBe("Showing 51–100 of 312");
  });
});
