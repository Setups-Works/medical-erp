import { describe, expect, it } from "vitest";
import { formatKeys } from "./keys";

describe("formatKeys", () => {
  it("leaves Windows names alone", () => {
    expect(formatKeys("Ctrl+Alt+B", false)).toBe("Ctrl+Alt+B");
  });
  it("writes Mac symbols", () => {
    expect(formatKeys("Ctrl+S", true)).toBe("⌘S");
    expect(formatKeys("Ctrl+Alt+B", true)).toBe("⌘⌥B");
    expect(formatKeys("Alt V", true)).toBe("⌥V");
    expect(formatKeys("Ctrl", true)).toBe("⌘");
    expect(formatKeys("Save · Ctrl+Shift+P", true)).toBe("Save · ⌘⇧P");
    expect(formatKeys("Enter next field · Ctrl+Delete remove line", true)).toBe("Enter next field · ⌘ Fn ⌫ remove line");
    expect(formatKeys("Delete this bill", true)).toBe("Delete this bill");
  });
});
