import { describe, expect, it } from "vitest";
import { ALL_SHORTCUTS, combosOf, conflictFor, isSequence, matchesCombo, shortcutById, shortcutKeys, shortcutsIn, withShortcut } from "@/config/shortcuts";
import { goToKeys } from "@/config/nav";

const ev = (key: string, mods: Partial<{ ctrlKey: boolean; metaKey: boolean; altKey: boolean; shiftKey: boolean }> = {}) => ({ key, ctrlKey: false, metaKey: false, altKey: false, shiftKey: false, ...mods });

describe("shortcut registry (NAV-04)", () => {
  it("is generated from the document with unique ids", () => {
    expect(ALL_SHORTCUTS.length).toBeGreaterThan(60);
    expect(new Set(ALL_SHORTCUTS.map((s) => s.id)).size).toBe(ALL_SHORTCUTS.length);
    expect(shortcutKeys("global.shortcut-sheet-for")).toBe("Ctrl+/");
    expect(shortcutById("nav.goto.p")?.route).toBe("/sales/pos");
    expect(shortcutById("nav.new.s")?.route).toBe("/sales/pos");
  });

  it("agrees with the G keys of the sidebar table", () => {
    for (const [key, item] of goToKeys()) expect(shortcutById(`nav.goto.${key}`)?.route, `G ${key}`).toBe(item.route);
  });

  it("matches combos, with Cmd standing in for Ctrl", () => {
    expect(matchesCombo(ev("k", { ctrlKey: true }), "Ctrl+K")).toBe(true);
    expect(matchesCombo(ev("k", { metaKey: true }), "Ctrl+K")).toBe(true);
    expect(matchesCombo(ev("k"), "Ctrl+K")).toBe(false);
    expect(matchesCombo(ev("/", { ctrlKey: true }), "Ctrl+/")).toBe(true);
    expect(matchesCombo(ev("b", { ctrlKey: true, altKey: true }), "Ctrl+Alt+B")).toBe(true);
    expect(matchesCombo(ev("b", { ctrlKey: true }), "Ctrl+Alt+B")).toBe(false);
    expect(matchesCombo(ev("F10"), "F10")).toBe(true);
    expect(matchesCombo(ev("ArrowLeft", { altKey: true }), "Alt+←")).toBe(true);
    expect(matchesCombo(ev("Delete", { ctrlKey: true }), "Ctrl+Del")).toBe(true);
    expect(matchesCombo(ev("Enter", { ctrlKey: true }), "Ctrl+Enter")).toBe(true);
    expect(matchesCombo(ev("p", { ctrlKey: true, shiftKey: true }), "Ctrl+Shift+P")).toBe(true);
  });

  it("splits alternatives and spots sequences", () => {
    expect(combosOf("Alt+← / Alt+→")).toEqual(["Alt+←", "Alt+→"]);
    expect(isSequence("G H")).toBe(true);
    expect(isSequence("Ctrl+K")).toBe(false);
    expect(shortcutsIn("goto").every((s) => isSequence(s.keys))).toBe(true);
  });

  it("puts the keys in a tooltip", () => {
    expect(withShortcut("Show menu", "global.show-hide-sidebar")).toBe("Show menu · Ctrl+B");
    expect(withShortcut("Nothing", "no.such.id")).toBe("Nothing");
  });

  it("never takes keys the browser reserves (rule 4)", () => {
    const reserved = ["Ctrl+N", "Ctrl+T", "Ctrl+W", "Ctrl+Tab", "Ctrl+Shift+N", "Ctrl+Shift+T", "Ctrl+Shift+W"];
    for (const s of ALL_SHORTCUTS.filter((x) => x.group !== "desktop")) for (const c of combosOf(s.keys)) expect(reserved, s.id).not.toContain(c);
  });

  it("offers Tally's voucher keys, each on a screen that exists, and gives way to every other shortcut", () => {
    const tally = shortcutsIn("tally");
    expect(tally.find((s) => s.keys === "F8")?.route).toBe("/sales/invoices/new");
    expect(tally.filter((s) => s.route).every((s) => s.live)).toBe(true);
    expect(new Set(tally.map((s) => s.keys)).size).toBe(tally.length);
    expect(conflictFor("grid.new-line", "F7")).toBeNull();
  });
});
