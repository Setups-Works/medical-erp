import { EmptyState } from "@meno/ui";

export type TopRow = { key: string; label: string; note?: string; value: string };

/** A short ranked list under a heading, in the order given. `value` is already formatted by the caller. */
export function TopList({ id, title, rows, emptyTitle }: { id: string; title: string; rows: TopRow[]; emptyTitle: string }) {
  return (
    <section className="flex flex-col gap-3" aria-labelledby={`${id}-title`}>
      <h2 id={`${id}-title`} className="text-[14px] font-medium text-ink">
        {title}
      </h2>
      {rows.length === 0 ? (
        <EmptyState title={emptyTitle} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid={id}>
          {rows.map((row) => (
            <li key={row.key} className="flex flex-wrap items-baseline gap-x-4 gap-y-1 px-4 py-3">
              <span className="min-w-0 flex-1 truncate text-ink">{row.label}</span>
              {row.note && <span className="text-[12.5px] text-ink-3">{row.note}</span>}
              <span className="font-mono tabular-nums text-ink">{row.value}</span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
