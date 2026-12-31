"use client";

import { cn } from "../cn";
import { Icon } from "../icons/icon";

/** Plain table parts for dense data (DESIGN_LANGUAGE §7): hairline rows, tinted header, numbers right-aligned in mono. */
export function Table({ className, ...props }: React.TableHTMLAttributes<HTMLTableElement>) {
  return (
    <div data-slot="table" className="relative overflow-x-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
      <table className={cn("w-full border-collapse text-left text-[13.5px] text-ink", className)} {...props} />
    </div>
  );
}
export const THead = (p: React.HTMLAttributes<HTMLTableSectionElement>) => <thead className="bg-side" {...p} />;
export const TBody = (p: React.HTMLAttributes<HTMLTableSectionElement>) => <tbody className="divide-y divide-line" {...p} />;
export const Tr = ({ className, ...p }: React.HTMLAttributes<HTMLTableRowElement>) => <tr className={cn("hover:bg-hover", className)} {...p} />;
export const Th = ({ className, numeric, ...p }: React.ThHTMLAttributes<HTMLTableCellElement> & { numeric?: boolean }) => (
  <th scope="col" className={cn("h-9 px-3 text-[12.5px] font-medium whitespace-nowrap text-ink-3", numeric && "text-right", className)} {...p} />
);
export const Td = ({ className, numeric, ...p }: React.TdHTMLAttributes<HTMLTableCellElement> & { numeric?: boolean }) => (
  <td className={cn("h-10 px-3 align-middle", numeric && "text-right font-mono tabular-nums", className)} {...p} />
);

export type SortState = { key: string; direction: "asc" | "desc" };

export type TableColumn<T> = {
  key: string;
  header: React.ReactNode;
  cell: (row: T) => React.ReactNode;
  /** Right-aligned mono for amounts, quantities and dates. */
  numeric?: boolean;
  /** Turns the header into a sort button; the server does the sorting (onSortChange). */
  sortable?: boolean;
  className?: string;
};

type DataTableProps<T> = {
  rows: readonly T[];
  getKey: (row: T) => string;
  columns: TableColumn<T>[];
  sort?: SortState | null;
  onSortChange?: (sort: SortState) => void;
  onRowClick?: (row: T) => void;
  loading?: boolean;
  emptyTitle: React.ReactNode;
  /** Accessible name of the table. */
  label: string;
  "data-testid"?: string;
};

/**
 * Table for reports and registers: sortable headers (aria-sort), optional row click, skeleton while loading, friendly empty
 * state. Server data stays with the caller (TanStack Query); this only draws it.
 */
export function DataTable<T>({ rows, getKey, columns, sort, onSortChange, onRowClick, loading, emptyTitle, label, "data-testid": testId }: DataTableProps<T>) {
  if (loading) {
    return (
      <div className="flex flex-col gap-2" aria-busy="true" aria-label="Loading">
        {[0, 1, 2, 3].map((i) => (
          <div key={i} className="h-10 animate-pulse rounded-ctl bg-hover" />
        ))}
      </div>
    );
  }
  if (rows.length === 0) {
    return <div data-testid={testId} className="flex flex-col items-center gap-3 rounded-tile py-10 text-center text-[13.5px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line)]">{emptyTitle}</div>;
  }
  return (
    <Table aria-label={label} data-testid={testId}>
      <THead>
        <tr>
          {columns.map((c) => {
            const active = sort?.key === c.key;
            return (
              <Th key={c.key} numeric={c.numeric} className={c.className} aria-sort={active ? (sort.direction === "asc" ? "ascending" : "descending") : undefined}>
                {c.sortable && onSortChange ? (
                  <button
                    type="button"
                    onClick={() => onSortChange({ key: c.key, direction: active && sort.direction === "asc" ? "desc" : "asc" })}
                    className="inline-flex items-center gap-1 rounded-tab hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  >
                    {c.header}
                    {active && <Icon name="chevron-down" className={cn("size-3.5", sort.direction === "asc" && "rotate-180")} />}
                  </button>
                ) : (
                  c.header
                )}
              </Th>
            );
          })}
        </tr>
      </THead>
      <TBody>
        {rows.map((row) => (
          <Tr
            key={getKey(row)}
            className={onRowClick ? "cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" : undefined}
            tabIndex={onRowClick ? 0 : undefined}
            onClick={onRowClick ? () => onRowClick(row) : undefined}
            onKeyDown={
              onRowClick
                ? (e) => {
                    // Only the row itself: Enter on a link inside it follows the link. Without preventDefault the same key press also clicks the close button of the panel it opened.
                    if (e.key !== "Enter" || e.target !== e.currentTarget) return;
                    e.preventDefault();
                    onRowClick(row);
                  }
                : undefined
            }
          >
            {columns.map((c) => (
              <Td key={c.key} numeric={c.numeric} className={c.className}>
                {c.cell(row)}
              </Td>
            ))}
          </Tr>
        ))}
      </TBody>
    </Table>
  );
}
