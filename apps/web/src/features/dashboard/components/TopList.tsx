import { EmptyState } from "@marunthagam/ui";
import { barHeights } from "../trend";
import { DashCard } from "./DashCard";
import { MeterRow } from "./MeterRow";

/** `amount` is the server's decimal string, used only to size the row's bar. */
export type TopRow = { key: string; label: string; note?: string; value: string; amount?: string | null };

/** A short ranked list in a card, in the order given. `value` is already formatted by the caller. */
export function TopList({ id, title, rows, emptyTitle, className }: { id: string; title: string; rows: TopRow[]; emptyTitle: string; className?: string }) {
  const widths = barHeights(rows.map((r) => r.amount ?? "0"));
  return (
    <DashCard title={title} className={className}>
      {rows.length === 0 ? (
        <EmptyState title={emptyTitle} />
      ) : (
        <ul className="flex flex-col" data-testid={id}>
          {rows.map((row, i) => (
            <MeterRow key={row.key} label={row.label} note={row.note} value={row.value} width={row.amount != null ? widths[i] : undefined} tone={i === 0 ? "accent" : "data"} />
          ))}
        </ul>
      )}
    </DashCard>
  );
}
