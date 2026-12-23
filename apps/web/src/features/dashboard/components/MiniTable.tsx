import { cn } from "./cn";

export type MiniColumn<T> = { key: string; header: string; cell: (row: T) => React.ReactNode; right?: boolean; className?: string };

/** The small table inside a dashboard card: hairline rows and no frame of its own. It scrolls sideways when it can't fit. */
export function MiniTable<T>({ label, rows, columns, getKey }: { label: string; rows: readonly T[]; columns: MiniColumn<T>[]; getKey: (row: T) => string }) {
  return (
    <div className="overflow-x-auto">
      <table aria-label={label} className="w-full border-collapse text-left text-[13.5px]">
        <thead>
          <tr className="border-b border-line">
            {columns.map((c) => (
              <th key={c.key} scope="col" className={cn("px-2.5 pb-2 text-[12px] font-normal whitespace-nowrap text-ink-3 first:pl-0 last:pr-0", c.right && "text-right")}>
                {c.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={getKey(row)} className="border-b border-line last:border-b-0">
              {columns.map((c) => (
                <td key={c.key} className={cn("px-2.5 py-[11px] whitespace-nowrap text-ink-2 first:pl-0 first:text-ink last:pr-0", c.right && "text-right tabular-nums", c.className)}>
                  {c.cell(row)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
