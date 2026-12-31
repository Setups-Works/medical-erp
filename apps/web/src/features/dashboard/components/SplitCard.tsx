import { EmptyState } from "@marunthagam/ui";
import { shares } from "../trend";
import { DashCard } from "./DashCard";

export type SplitRow = { key: string; label: string; note?: string; value: string; amount: string };

const SHADES = ["bg-accent", "bg-accent/60", "bg-accent/35", "bg-line-3", "bg-line-2"];

/**
 * How a total divides, as one stacked bar and a row per part. The bar's proportions come from flex-grow, so no money is
 * added or divided for it. `total` is the server's own total, already formatted.
 */
export function SplitCard({ id, title, note, total, rows, emptyTitle, href, linkLabel, className }: { id: string; title: string; note?: string; total?: string; rows: SplitRow[]; emptyTitle: string; href?: string; linkLabel?: string; className?: string }) {
  const percent = shares(rows.map((r) => r.amount));
  return (
    <DashCard title={title} note={note} href={href} linkLabel={linkLabel} className={className}>
      {rows.length === 0 ? (
        <EmptyState title={emptyTitle} />
      ) : (
        <>
          {total && <p className="mt-0.5 mb-3.5 text-[30px] leading-[1.1] font-medium tracking-[-0.03em] break-words tabular-nums text-ink">{total}</p>}
          <div className="mb-2 flex h-1.5 gap-0.5 overflow-hidden rounded-pill" aria-hidden="true">
            {rows.map((r, i) => (
              <i key={r.key} className={`basis-0 ${SHADES[i % SHADES.length]}`} style={{ flexGrow: Math.max(Number(r.amount) || 0, 0) }} />
            ))}
          </div>
          <ul data-testid={id}>
            {rows.map((r, i) => (
              <li key={r.key} className="flex items-center gap-2.5 border-b border-line py-[11px] text-[13.5px] last:border-b-0 last:pb-0">
                <i className={`size-2 shrink-0 rounded-[2px] ${SHADES[i % SHADES.length]}`} aria-hidden="true" />
                <span className="min-w-0 flex-1 truncate text-ink">{r.label}</span>
                {r.note && <span className="text-[12.5px] text-ink-4">{r.note}</span>}
                <span className="text-[12.5px] tabular-nums text-ink-4">{percent[i]}%</span>
                <span className="tabular-nums text-ink">{r.value}</span>
              </li>
            ))}
          </ul>
        </>
      )}
    </DashCard>
  );
}
