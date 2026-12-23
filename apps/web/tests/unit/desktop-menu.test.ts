import { describe, expect, it } from "vitest";
import { buildMenu } from "@/config/nav";
import { desktopMenu } from "@/features/desktop/menu";

const has = (...codes: string[]) => (p: string) => codes.includes(p);
const routes = (d: ReturnType<typeof desktopMenu>) => d.go.flatMap((g) => g.sections.flatMap((s) => s.items.map((i) => i.route)));

describe("desktop menu data (NAV-03)", () => {
  it("lists only what the person may open", () => {
    const d = desktopMenu(buildMenu("RETAIL", has("sales.invoice.view")), has("sales.invoice.view"));
    expect(routes(d)).toContain("/sales/invoices/");
    expect(routes(d)).not.toContain("/sales/quotations/");
    expect(d.create.map((c) => c.route)).not.toContain("/masters/suppliers/new/");
  });

  it("follows the edition", () => {
    const all = () => true;
    expect(routes(desktopMenu(buildMenu("RETAIL", all), all))).not.toContain("/dashboard/wholesale/");
    expect(routes(desktopMenu(buildMenu("WHOLESALE", all), all))).toContain("/dashboard/wholesale/");
  });

  it("offers the create actions of pages in the menu", () => {
    const all = () => true;
    expect(desktopMenu(buildMenu("BOTH", all), all).create.map((c) => c.route)).toContain("/masters/suppliers/new/");
  });
});
