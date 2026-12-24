import { describe, expect, it } from "vitest";
import { matchesCombo, shortcutKeys } from "@/config/shortcuts";
import { ctrlAAccepts, nextRowIndex } from "@/lib/keyboardNav";

describe("row movement", () => {
  it("enters the list, stops at the last row and leaves above the first", () => {
    expect(nextRowIndex(-1, "ArrowDown", 3)).toBe(0);
    expect(nextRowIndex(2, "ArrowDown", 3)).toBe(2);
    expect(nextRowIndex(1, "ArrowUp", 3)).toBe(0);
    expect(nextRowIndex(0, "ArrowUp", 3)).toBeNull();
    expect(nextRowIndex(1, "Home", 3)).toBe(0);
    expect(nextRowIndex(1, "End", 3)).toBe(2);
    expect(nextRowIndex(-1, "ArrowDown", 0)).toBeNull();
  });
});

describe("Ctrl+A, the Tally accept key", () => {
  it("saves only when selecting the text would change nothing", () => {
    expect(ctrlAAccepts(null)).toBe(true);
    expect(ctrlAAccepts({ value: "", selectionStart: 0, selectionEnd: 0 })).toBe(true);
    expect(ctrlAAccepts({ value: "abc", selectionStart: 3, selectionEnd: 3 })).toBe(false);
    expect(ctrlAAccepts({ value: "abc", selectionStart: 0, selectionEnd: 3 })).toBe(true);
  });
});

describe("Tally keys in the registry", () => {
  it("are documented", () => {
    expect(shortcutKeys("form.accept-and-save")).toBe("Ctrl+A");
    expect(shortcutKeys("global.go-to-screen")).toBe("Alt+G");
    expect(shortcutKeys("list.create-new-tally")).toBe("Alt+C");
    expect(shortcutKeys("global.focus-the-menu")).toBe("Alt+M");
  });

  it("match Alt+letter on a Mac, where Option changes the typed character", () => {
    expect(matchesCombo({ key: "©", code: "KeyG", ctrlKey: false, metaKey: false, altKey: true, shiftKey: false }, "Alt+G")).toBe(true);
  });
});
