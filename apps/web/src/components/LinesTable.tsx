"use client";

import { useRef } from "react";
import { Button, Icon, cn, moveInGrid } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";

export type LineColumn<T> = { key: string; header: string; numeric?: boolean; cell: (row: T, index: number) => React.ReactNode };

type Props<T> = {
  label: string;
  rows: readonly T[];
  getKey: (row: T) => string;
  /** The first column names the line; it is the title of the card on a phone. */
  columns: LineColumn<T>[];
  onRemove?: (index: number) => void;
  removeLabel?: (row: T) => string;
  removeTestId?: string;
  /** Enter on the last field of the last line, usually back to the search. */
  onDone?: () => void;
  "data-testid"?: string;
  rowTestId?: string;
};

const FIELDS = "input:not([disabled]):not([type=checkbox])";

/**
 * The dense lines grid of a document being typed, with the look and keys of the purchase one: Enter goes to the next field and
 * after the last one to `onDone`, Shift+Enter back, ↑ ↓ change line, Ctrl+Delete removes the line. On a phone each line is a card.
 */
export function LinesTable<T>({ label, rows, getKey, columns, onRemove, removeLabel, removeTestId, onDone, "data-testid": testId, rowTestId }: Props<T>) {
  const root = useRef<HTMLDivElement>(null);
  const wide = useMediaQuery("(min-width: 768px)");
  const [title, ...others] = columns;

  const onKeyDown = (e: React.KeyboardEvent) => {
    const at = e.target as HTMLElement;
    if (e.defaultPrevented || !(at instanceof HTMLInputElement) || at.getAttribute("aria-expanded") === "true") return;
    const lines = Array.from(root.current?.querySelectorAll<HTMLElement>("[data-line]") ?? []);
    const row = lines.findIndex((l) => l.contains(at));
    const fields = (n: number) => Array.from(lines[n]?.querySelectorAll<HTMLInputElement>(FIELDS) ?? []);
    const col = fields(row).indexOf(at);
    if (row < 0 || col < 0) return;
    const move = moveInGrid({ row, col }, e.key, { shift: e.shiftKey, ctrl: e.ctrlKey || e.metaKey }, rows.length, fields(row).length);
    if (!move || (e.key === "Enter" && (e.ctrlKey || e.metaKey))) return;
    e.preventDefault();
    if ("cell" in move) {
      // A line with nothing to type (all returned already) is stepped over.
      const step = move.cell.row < row ? -1 : 1;
      let to = move.cell.row;
      while (to !== row && lines[to] && fields(to).length === 0) to += step;
      const field = fields(to)[move.cell.col] ?? fields(to).at(-1);
      if (field) {
        field.focus();
        field.select();
      } else if (step === 1) onDone?.();
    } else if ("addRow" in move) onDone?.();
    else onRemove?.(move.removeRow);
  };

  const removeButton = (row: T, i: number) =>
    onRemove && (
      <Button type="button" variant="ghost" size="icon" tabIndex={-1} aria-label={removeLabel?.(row) ?? `Remove line ${i + 1}`} onClick={() => onRemove(i)} data-testid={removeTestId}>
        <Icon name="x" />
      </Button>
    );

  if (!wide) {
    return (
      <div ref={root} onKeyDown={onKeyDown} data-testid={testId}>
        <ul aria-label={label} className="divide-y divide-line border-t border-line">
          {rows.map((row, i) => (
            <li key={getKey(row)} data-line data-testid={rowTestId} className="flex flex-col gap-3 px-4 py-3 text-[13px]">
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0 font-medium break-words text-ink">{title?.cell(row, i)}</div>
                {removeButton(row, i)}
              </div>
              <div className="grid grid-cols-2 gap-3">
                {others.map((c) => (
                  <div key={c.key} className="flex min-w-0 flex-col gap-1 [&_input:not([type=checkbox])]:w-full">
                    <span className="text-[12.5px] text-ink-3">{c.header}</span>
                    <div className={cn("text-ink", c.numeric && "font-mono tabular-nums")}>{c.cell(row, i)}</div>
                  </div>
                ))}
              </div>
            </li>
          ))}
        </ul>
      </div>
    );
  }

  const th = "h-9 bg-side px-2 text-[12.5px] font-medium whitespace-nowrap text-ink-3";
  return (
    <div ref={root} onKeyDown={onKeyDown} className="overflow-x-auto border-t border-line" data-testid={testId}>
      <table className="w-full border-collapse text-left text-[13px] text-ink" aria-label={label}>
        <thead className="border-b border-line">
          <tr>
            <th scope="col" className={cn(th, "pl-4")}>#</th>
            {columns.map((c) => <th key={c.key} scope="col" className={cn(th, c.numeric && "text-right")}>{c.header}</th>)}
            {onRemove && <th scope="col" className={cn(th, "w-10 min-w-10")}><span className="sr-only">Remove</span></th>}
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {rows.map((row, i) => (
            <tr key={getKey(row)} data-line data-testid={rowTestId} className="focus-within:bg-hover">
              <td className="pr-1.5 pl-4 font-mono text-[12px] text-ink-4 tabular-nums">{i + 1}</td>
              {columns.map((c, k) => (
                <td key={c.key} className={cn("px-2 py-1.5", k === 0 && "min-w-44 font-medium break-words", c.numeric && "text-right font-mono tabular-nums [&_input]:ml-auto [&_input]:block [&_input]:h-8 [&_input]:px-2 [&_input]:text-right [&_input]:text-[13px]")}>
                  {c.cell(row, i)}
                </td>
              ))}
              {onRemove && <td className="px-1">{removeButton(row, i)}</td>}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
