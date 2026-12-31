import { describe, expect, it } from "vitest";
import type { HomeInsight, HomeWidget } from "@marunthagam/api-client";
import { arrangeWidgets, insightText, redirectTarget, widgetValue } from "@/features/dashboard/home";
import { matchPages, permissionOf, step } from "@/features/search/utils";
import type { NavItemSpec } from "@/config/nav";

const insight = (code: string, params: Record<string, string>): HomeInsight => ({ code, tone: "WARN", route: "/x", params });

describe("insightText (ANX-05)", () => {
  it("says a sales fall in plain words", () => {
    expect(insightText(insight("SALES_TREND", { changePct: "-32.5", now: "54000.00", before: "80000.00" }))).toBe("Sales this month are down 32.5% against the same days last month (₹54,000.00 now, ₹80,000.00 then).");
  });
  it("says a medicine's change", () => {
    expect(insightText(insight("ITEM_TREND", { item: "Paracetamol 500", changePct: "41.0" }))).toBe("Sales of Paracetamol 500 are up 41.0% against the same days last month.");
  });
  it("makes counts agree with the noun", () => {
    expect(insightText(insight("LOW_STOCK", { count: "1" }))).toBe("1 medicine is at or below the reorder level.");
    expect(insightText(insight("LOW_STOCK", { count: "7" }))).toBe("7 medicines are at or below the reorder level.");
    expect(insightText(insight("NEAR_EXPIRY", { count: "1", value: "10.00", days: "90" }))).toContain("1 batch expires within 90 days");
  });
});

describe("widgets", () => {
  const w = (over: Partial<HomeWidget>): HomeWidget => ({ code: "A", group: "Sales", label: "A", kind: "MONEY", status: "READY", value: "1234.50", ...over });
  it("formats money and leaves counts alone", () => {
    expect(widgetValue(w({}))).toBe("₹1,234.50");
    expect(widgetValue(w({ kind: "COUNT", value: "7" }))).toBe("7");
  });
  it("has no figure when not available", () => {
    expect(widgetValue(w({ status: "NOT_AVAILABLE", value: undefined }))).toBeNull();
  });
  it("puts the six headline figures first in the demo's order and loses no widget", () => {
    const g = arrangeWidgets([w({ code: "INVOICES", kind: "COUNT" }), w({ code: "PAYABLES", kind: "MONEY" }), w({ code: "FAST_MOVING", kind: "LIST" }), w({ code: "TODAY_SALES", kind: "MONEY" })]);
    expect([g.headline, g.more, g.lists].map((l) => l.map((x) => x.code))).toEqual([["TODAY_SALES", "PAYABLES"], ["INVOICES"], ["FAST_MOVING"]]);
  });
  it("moves the other figures to the top for someone with none of the six", () => {
    const g = arrangeWidgets([w({ code: "LOW_STOCK", kind: "COUNT" })]);
    expect(g.headline.map((x) => x.code)).toEqual(["LOW_STOCK"]);
    expect(g.more).toEqual([]);
  });
});

describe("redirectTarget (DSH-01)", () => {
  it("moves a person to their landing once", () => {
    expect(redirectTarget("/sales/pos", false)).toBe("/sales/pos/");
    expect(redirectTarget("/sales/pos", true)).toBeNull();
  });
  it("stays on the home dashboard", () => {
    expect(redirectTarget("/dashboard", false)).toBeNull();
    expect(redirectTarget(undefined, false)).toBeNull();
  });
});

describe("command search (NAV-02)", () => {
  const item = (label: string, route: string, permission?: string, over: Partial<NavItemSpec> = {}): NavItemSpec => ({ group: "Sales", label, route, edition: "B", features: [], permission, live: true, ...over });
  const items = [item("Sales invoices", "/sales/invoices", "sales.invoice.view"), item("Invoice print", "/sales/print", "sales.invoice.view", { section: "Bills" }), item("Secret", "/admin/secret", "admin.x.manage"), item("Soon", "/soon", undefined, { live: false })];
  const has = (p: string) => p === "sales.invoice.view";
  it("lists only screens the person may open, label prefix first", () => {
    expect(matchPages(items, has, "inv").map((h) => h.label)).toEqual(["Invoice print", "Sales invoices"]);
    expect(matchPages(items, has, "secret")).toEqual([]);
    expect(matchPages(items, has, "soon")).toEqual([]);
  });
  it("shows the first openable screens for an empty box", () => {
    expect(matchPages(items, has, "").map((h) => h.href)).toEqual(["/sales/invoices/", "/sales/print/"]);
  });
  it("reads a list's permission from the menu", () => {
    expect(permissionOf(items, "/sales/invoices")).toBe("sales.invoice.view");
    expect(permissionOf(items, "/nope")).toBeUndefined();
  });
  it("wraps the arrow keys", () => {
    expect(step(0, 3, -1)).toBe(2);
    expect(step(2, 3, 1)).toBe(0);
    expect(step(0, 0, 1)).toBe(0);
  });
});
