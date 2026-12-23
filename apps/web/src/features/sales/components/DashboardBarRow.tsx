/**
 * One row of a dashboard list: a label, a note, a value and a thin bar (tokens only). The bar is decoration, the
 * figures beside it carry the meaning. `value` is already formatted by the caller.
 */
export function DashboardBarRow({ label, note, value, width }: { label: React.ReactNode; note?: string; value: string; width: number }) {
  return (
    <li className="flex flex-col gap-1.5 px-4 py-3">
      <div className="flex flex-wrap items-baseline gap-x-4 gap-y-1">
        <span className="min-w-0 flex-1 truncate text-ink">{label}</span>
        {note && <span className="text-[12.5px] text-ink-3">{note}</span>}
        <span className="font-mono tabular-nums text-ink">{value}</span>
      </div>
      <span className="block h-1.5 overflow-hidden rounded-pill bg-sunken" aria-hidden="true">
        <span className="block h-full rounded-pill bg-data" style={{ width: `${width}%` }} />
      </span>
    </li>
  );
}
