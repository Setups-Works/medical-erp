import { describe, expect, it } from "vitest";
import { moveInGrid } from "../src/patterns/gridNav";

describe("moveInGrid (document grid keyboard)", () => {
  const go = (row: number, col: number, key: string, mods = {}, rows = 3, cols = 4) => moveInGrid({ row, col }, key, mods, rows, cols);

  it("Enter moves to the next cell, then wraps to the next line", () => {
    expect(go(0, 0, "Enter")).toEqual({ cell: { row: 0, col: 1 } });
    expect(go(0, 3, "Enter")).toEqual({ cell: { row: 1, col: 0 } });
  });
  it("Enter on the very last cell asks for a new line", () => {
    expect(go(2, 3, "Enter")).toEqual({ addRow: true });
  });
  it("Shift+Enter goes back, to the end of the previous line, and stops at the start", () => {
    expect(go(1, 2, "Enter", { shift: true })).toEqual({ cell: { row: 1, col: 1 } });
    expect(go(1, 0, "Enter", { shift: true })).toEqual({ cell: { row: 0, col: 3 } });
    expect(go(0, 0, "Enter", { shift: true })).toBeNull();
  });
  it("arrows change line in the same column and stop at the ends", () => {
    expect(go(0, 2, "ArrowDown")).toEqual({ cell: { row: 1, col: 2 } });
    expect(go(2, 2, "ArrowDown")).toBeNull();
    expect(go(1, 2, "ArrowUp")).toEqual({ cell: { row: 0, col: 2 } });
    expect(go(0, 2, "ArrowUp")).toBeNull();
  });
  it("Ctrl+Delete removes the line; a plain Delete is left to the field", () => {
    expect(go(1, 1, "Delete", { ctrl: true })).toEqual({ removeRow: 1 });
    expect(go(1, 1, "Delete")).toBeNull();
  });
  it("does nothing for an empty grid or other keys", () => {
    expect(go(0, 0, "Enter", {}, 0, 0)).toBeNull();
    expect(go(0, 0, "a")).toBeNull();
  });
});
