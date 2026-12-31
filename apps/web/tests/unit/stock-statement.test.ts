import { describe, expect, it } from "vitest";
import type { StockStatementRow } from "@marunthagam/api-client";
import { statementEmailFor, statementFilter } from "@marunthagam/validation";
import { groupByCompany, monthLabel, monthOptions, qty } from "@/features/stock-statement/utils";

const row = (itemId: string, manufacturerId?: string, manufacturerName?: string): StockStatementRow => ({ itemId, itemName: itemId, manufacturerId, manufacturerName });

describe("stock statement utils", () => {
  it("lists this month and the 23 before it, across a year end", () => {
    const options = monthOptions("2026-02");
    expect(options).toHaveLength(24);
    expect(options[0]).toEqual({ value: "2026-02", label: "February 2026" });
    expect(options[1]?.value).toBe("2026-01");
    expect(options[2]?.value).toBe("2025-12");
    expect(options[23]?.value).toBe("2024-03");
    expect(monthLabel("2025-12")).toBe("December 2025");
  });

  it("groups the page's rows under their company, those without one as their own group", () => {
    const groups = groupByCompany([row("a", "m1", "Acme"), row("b", "m1", "Acme"), row("c", "m2", "Zed"), row("d")]);
    expect(groups.map((g) => [g.name, g.rows.length])).toEqual([["Acme", 2], ["Zed", 1], ["No company", 1]]);
  });

  it("shows quantities without trailing zeros and never as floats", () => {
    expect(qty("100.0000")).toBe("100");
    expect(qty("2.5000")).toBe("2.5");
    expect(qty("-1.0000")).toBe("-1");
    expect(qty("0.0000")).toBe("0");
    expect(qty("0.1000")).toBe("0.1");
    expect(qty(undefined)).toBe("0");
  });
});

describe("statement forms", () => {
  it("takes this month or an earlier one", () => {
    const f = statementFilter("2026-12");
    expect(f.safeParse({ month: "2026-12" }).success).toBe(true);
    expect(f.safeParse({ month: "2025-01" }).success).toBe(true);
    expect(f.safeParse({ month: "2027-01" }).success).toBe(false);
    expect(f.safeParse({ month: "2026-13" }).success).toBe(false);
    expect(f.safeParse({ month: "" }).success).toBe(false);
  });

  it("needs a company to email", () => {
    const f = statementEmailFor("2026-12");
    expect(f.safeParse({ month: "2026-11", manufacturerId: "" }).success).toBe(false);
    expect(f.safeParse({ month: "2026-11", manufacturerId: "m1" }).success).toBe(true);
  });
});
