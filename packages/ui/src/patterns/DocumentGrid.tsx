"use client";

import { useRef } from "react";
import { cn } from "../cn";
import { Button } from "../components/button";
import { useKeyText } from "../components/useKeyText";
import { Icon } from "../icons/icon";
import { moveInGrid, type Cell } from "./gridNav";

export type GridColumn<T> = {
  key: string;
  header: React.ReactNode;
  /** CSS width of the column, e.g. "120px"; the first flexible column takes the rest. */
  width?: string;
  numeric?: boolean;
  /** Render the cell. Put the <Input> / <Combobox> here; the grid moves focus between them. */
  cell: (row: T, rowIndex: number) => React.ReactNode;
};

type DocumentGridProps<T> = {
  rows: readonly T[];
  getKey: (row: T) => string;
  columns: GridColumn<T>[];
  onAddRow: () => void;
  onRemoveRow: (index: number) => void;
  /** Accessible name, e.g. "Purchase lines". */
  label: string;
  addLabel?: string;
  disabled?: boolean;
  "data-testid"?: string;
};

const FOCUSABLE = "input:not([disabled]), button:not([disabled]), [role=combobox]:not([disabled]), textarea:not([disabled])";

/**
 * Line-entry grid for bills, purchases and returns (DESIGN_LANGUAGE §9): built for a keyboard, not a mouse. Enter moves to
 * the next field and, on the last field, adds a line; Shift+Enter goes back; ↑ / ↓ change line; Ctrl+Delete removes the
 * line. The grid owns movement and the "add / remove" buttons; the caller owns the values (React Hook Form field array)
 * and every calculation (billing-engine), so money never passes through here.
 */
export function DocumentGrid<T>({ rows, getKey, columns, onAddRow, onRemoveRow, label, addLabel = "Add line", disabled, "data-testid": testId }: DocumentGridProps<T>) {
  const keys = useKeyText();
  const body = useRef<HTMLTableSectionElement>(null);
  const pendingFocus = useRef<Cell | null>(null);

  const focusCell = (cell: Cell) => {
    const td = body.current?.querySelector<HTMLElement>(`td[data-cell="${cell.row}:${cell.col}"]`);
    const target = td?.querySelector<HTMLElement>(FOCUSABLE);
    if (target) {
      target.focus();
      if (target instanceof HTMLInputElement) target.select();
      return true;
    }
    return false;
  };

  // A line added with Enter on the last cell: focus its first cell once it has rendered.
  const afterRender = (node: HTMLTableSectionElement | null) => {
    body.current = node;
    if (node && pendingFocus.current && focusCell(pendingFocus.current)) pendingFocus.current = null;
  };

  const onKeyDown = (e: React.KeyboardEvent<HTMLTableSectionElement>) => {
    if (e.defaultPrevented || disabled) return;
    const td = (e.target as HTMLElement).closest<HTMLElement>("td[data-cell]");
    if (!td) return;
    // Only plain fields: Enter on a button still presses it; an open combobox list keeps its own Enter / arrows.
    const t = e.target as HTMLElement;
    if (!(t instanceof HTMLInputElement) || t.getAttribute("aria-expanded") === "true") return;
    const [row, col] = (td.dataset.cell ?? "0:0").split(":").map(Number) as [number, number];
    const move = moveInGrid({ row, col }, e.key, { shift: e.shiftKey, ctrl: e.ctrlKey || e.metaKey }, rows.length, columns.length);
    if (!move) return;
    e.preventDefault();
    if ("cell" in move) focusCell(move.cell);
    else if ("addRow" in move) {
      pendingFocus.current = { row: rows.length, col: 0 };
      onAddRow();
    } else {
      onRemoveRow(move.removeRow);
      focusCell({ row: Math.max(0, Math.min(move.removeRow, rows.length - 2)), col });
    }
  };

  return (
    <div className="flex flex-col gap-2" data-testid={testId}>
      <div className="overflow-x-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
        <table className="w-full min-w-[640px] border-collapse text-[13.5px] text-ink" aria-label={label}>
          <thead className="bg-side">
            <tr>
              <th scope="col" className="h-9 w-10 px-3 text-right text-[12.5px] font-medium text-ink-3">
                #
              </th>
              {columns.map((c) => (
                <th key={c.key} scope="col" style={{ width: c.width }} className={cn("h-9 px-2 text-[12.5px] font-medium whitespace-nowrap text-ink-3", c.numeric ? "text-right" : "text-left")}>
                  {c.header}
                </th>
              ))}
              <th className="w-10" aria-label="Remove" />
            </tr>
          </thead>
          <tbody ref={afterRender} onKeyDown={onKeyDown} className="divide-y divide-line">
            {rows.map((row, r) => (
              <tr key={getKey(row)} className="focus-within:bg-hover">
                <td className="px-3 text-right font-mono text-[12px] text-ink-3 tabular-nums">{r + 1}</td>
                {columns.map((c, i) => (
                  <td key={c.key} data-cell={`${r}:${i}`} className={cn("px-1 py-1", c.numeric && "[&_input]:text-right [&_input]:font-mono [&_input]:tabular-nums")}>
                    {c.cell(row, r)}
                  </td>
                ))}
                <td className="px-1">
                  <Button variant="ghost" size="icon" aria-label={`Remove line ${r + 1}`} disabled={disabled} onClick={() => onRemoveRow(r)} tabIndex={-1}>
                    <Icon name="trash" />
                  </Button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-2 text-[12.5px] text-ink-3">
        <Button variant="outline" size="sm" onClick={onAddRow} disabled={disabled}>
          {addLabel}
        </Button>
        <span className="hidden sm:inline">{keys("Enter next field · Shift+Enter back · ↑ ↓ line · Ctrl+Delete remove line")}</span>
      </div>
    </div>
  );
}
