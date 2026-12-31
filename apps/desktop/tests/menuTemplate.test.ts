import { describe, expect, it, vi } from "vitest";
import { buildTemplate, parseMenuData, type MenuActions } from "../src/main/menuTemplate";

const actions = (): MenuActions => ({ go: vi.fn(), command: vi.fn(), back: vi.fn(), forward: vi.fn(), newWindow: vi.fn(), otherWindow: vi.fn(), lightGraphics: vi.fn(), checkForUpdates: vi.fn(), showLogs: vi.fn(), print: vi.fn(), savePdf: vi.fn() });
const data = parseMenuData({
  go: [{ label: "Sales", sections: [{ name: null, items: [{ label: "POS Billing", route: "/sales/pos/", shortcut: "G P" }, { label: "Bad", route: "//evil.example" }] }] }],
  create: [{ label: "POS bill", route: "/sales/pos/", shortcut: "N S" }, { label: "Also bad", route: "https://evil.example" }],
  vouchers: [{ label: "Sales invoice", route: "/sales/invoices/new/", shortcut: "F8" }, { label: "Bad too", route: "javascript:1" }],
});
type Item = { label?: string; submenu?: unknown; click?: () => void };
const labels = (items: unknown) => (items as Item[]).map((i) => i.label);
const menu = (items: unknown, label: string) => (items as Item[]).find((i) => i.label === label)!.submenu as Item[];

describe("desktop menu bar", () => {
  it("drops anything that is not an app path", () => {
    expect(data!.go[0]!.sections[0]!.items.map((i) => i.label)).toEqual(["POS Billing"]);
    expect(data!.create.map((i) => i.label)).toEqual(["POS bill"]);
    expect(parseMenuData("nonsense")).toBeNull();
  });

  it("shows Go and New for a signed-in person and opens their pages", () => {
    const a = actions();
    const t = buildTemplate(data, a, { mac: false, isDev: false });
    expect(labels(t)).toEqual(["&File", "&Edit", "&View", "&Go", "&New", "V&ouchers", "&Tools", "&Window", "&Help"]);
    menu(menu(t, "&Go"), "Sales")[0]!.click!();
    expect(a.go).toHaveBeenCalledWith("/sales/pos/");
    menu(t, "&File").find((i) => i.label === "Sign out")!.click!();
    expect(a.command).toHaveBeenCalledWith("sign-out");
  });

  it("offers the vouchers and the counter's tools, only for pages this person may open", () => {
    const a = actions();
    const t = buildTemplate(data, a, { mac: true, isDev: false });
    expect(labels(menu(t, "V&ouchers"))).toEqual(["Sales invoice\tF8"]);
    const tools = menu(t, "&Tools");
    expect(labels(tools)).not.toContain("Devices and printers…");
    tools[0]!.click!();
    expect(a.command).toHaveBeenCalledWith("shortcut:desktop.sync-now-dsk");
    menu(t, "&File").find((i) => i.label === "Print this page…")!.click!();
    expect(a.print).toHaveBeenCalled();
  });

  it("names no screen before sign-in", () => {
    const t = buildTemplate(null, actions(), { mac: false, isDev: false });
    expect(labels(t)).toEqual(["&File", "&Edit", "&View", "&Window", "&Help"]);
    expect(labels(menu(t, "&File"))).not.toContain("Sign out");
  });
});
