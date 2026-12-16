import { afterEach, describe, expect, it } from "vitest";
import { comboFromEvent, conflictFor, defaultKeys, isChangeable, setShortcutOverrides, shortcutById, shortcutKeys, shortcutsIn } from "@/config/shortcuts";

const ev = (key: string, mods: Partial<Record<"ctrlKey" | "altKey" | "shiftKey" | "metaKey", boolean>> = {}) => ({ key, ctrlKey: false, altKey: false, shiftKey: false, metaKey: false, ...mods });

afterEach(() => setShortcutOverrides(new Map()));

describe("comboFromEvent", () => {
  it("writes keys as the document does", () => {
    expect(comboFromEvent(ev("F7"))).toBe("F7");
    expect(comboFromEvent(ev("b", { ctrlKey: true, altKey: true }))).toBe("Ctrl+Alt+B");
    expect(comboFromEvent(ev("ArrowDown", { ctrlKey: true }))).toBe("Ctrl+↓");
    expect(comboFromEvent(ev("s", { metaKey: true, shiftKey: true }))).toBe("Ctrl+Shift+S");
  });

  it("refuses a lone key, Shift alone and a modifier on its own", () => {
    expect(comboFromEvent(ev("s"))).toBeNull();
    expect(comboFromEvent(ev("S", { shiftKey: true }))).toBeNull();
    expect(comboFromEvent(ev("Control", { ctrlKey: true }))).toBeNull();
    expect(comboFromEvent(ev("F7", { shiftKey: true }))).toBeNull();
  });
});

describe("conflictFor", () => {
  it("names the shortcut that already has the keys, whatever its group", () => {
    expect(conflictFor("grid.new-line", "F2")).toContain("Item search");
    expect(conflictFor("grid.item-search-barcode", "F2")).toBeNull();
  });

  it("keeps the browser's own keys", () => {
    expect(conflictFor("grid.new-line", "Ctrl+W")).toContain("browser");
  });

  it("counts the keys a person already changed", () => {
    setShortcutOverrides(new Map([["grid.new-line", "F7"]]));
    expect(conflictFor("grid.item-search-barcode", "F7")).toContain("New line");
    expect(conflictFor("grid.new-line", "F2")).toContain("Item search");
  });
});

describe("the keys in force", () => {
  it("answer with a person's own keys and fall back to the document's", () => {
    expect(shortcutKeys("grid.save-post-confirm")).toBe("F10");
    setShortcutOverrides(new Map([["grid.save-post-confirm", "Ctrl+Alt+S"]]));
    expect(shortcutKeys("grid.save-post-confirm")).toBe("Ctrl+Alt+S");
    expect(shortcutById("grid.save-post-confirm")?.keys).toBe("Ctrl+Alt+S");
    expect(shortcutsIn("grid").find((s) => s.id === "grid.save-post-confirm")?.keys).toBe("Ctrl+Alt+S");
    expect(defaultKeys("grid.save-post-confirm")).toBe("F10");
  });

  it("let only single combinations be changed", () => {
    expect(isChangeable({ id: "a", group: "grid", keys: "F10", action: "x" })).toBe(true);
    expect(isChangeable({ id: "a", group: "goto", keys: "G H", action: "x" })).toBe(false);
    expect(isChangeable({ id: "a", group: "global", keys: "Alt+← / Alt+→", action: "x" })).toBe(false);
    expect(isChangeable({ id: "a", group: "desktop", keys: "F9", action: "x" })).toBe(false);
  });
});
