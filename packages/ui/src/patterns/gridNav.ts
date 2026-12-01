/** Keyboard movement of the document grid, kept pure so it is unit-tested without a browser. */
export type Cell = { row: number; col: number };
export type GridMove = { cell: Cell } | { addRow: true } | { removeRow: number } | null;

/**
 * Enter → next cell, wrapping to the first cell of the next row; Enter on the very last cell asks for a new row.
 * Shift+Enter goes back. ArrowDown / ArrowUp move between rows in the same column. Ctrl+Delete removes the row.
 * Anything else is left to the field itself.
 */
export function moveInGrid(from: Cell, key: string, mods: { shift?: boolean; ctrl?: boolean }, rows: number, cols: number): GridMove {
  if (rows <= 0 || cols <= 0) return null;
  const last = { row: rows - 1, col: cols - 1 };
  if (key === "Delete" && mods.ctrl) return { removeRow: from.row };
  if (key === "Enter") {
    if (mods.shift) {
      if (from.col > 0) return { cell: { row: from.row, col: from.col - 1 } };
      return from.row > 0 ? { cell: { row: from.row - 1, col: last.col } } : null;
    }
    if (from.col < last.col) return { cell: { row: from.row, col: from.col + 1 } };
    return from.row < last.row ? { cell: { row: from.row + 1, col: 0 } } : { addRow: true };
  }
  if (key === "ArrowDown") return from.row < last.row ? { cell: { row: from.row + 1, col: from.col } } : null;
  if (key === "ArrowUp") return from.row > 0 ? { cell: { row: from.row - 1, col: from.col } } : null;
  return null;
}
