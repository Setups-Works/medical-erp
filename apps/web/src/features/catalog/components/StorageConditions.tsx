"use client";

import { type StorageCondition } from "@marunthagam/api-client";
import { Badge, Button, EmptyState, Skeleton } from "@marunthagam/ui";
import { statusMatches, temperatureText, type StatusFilter } from "../utils";

/**
 * Storage conditions (CAT-06): a name, an optional temperature range in °C and a cold-chain flag, for example
 * "2–8 °C, cold chain". Never deleted: made inactive from the edit form. What the cold-chain flag does at goods
 * receipt comes with the purchase module.
 */
export function StorageConditions({ rows, loading, status, onEdit }: { rows: StorageCondition[] | undefined; loading: boolean; status: StatusFilter; onEdit: (condition: StorageCondition) => void }) {
  const visible = (rows ?? []).filter((r) => statusMatches(status, r.active));

  return (
    <section className="flex min-w-0 flex-col gap-3" data-testid="storage-conditions" aria-label="Storage conditions">
      <h2 className="text-[13.5px] font-medium text-ink">Storage conditions</h2>
      {loading ? (
        <Skeleton className="h-24 rounded-card" />
      ) : visible.length === 0 ? (
        <EmptyState title="No storage conditions yet." className="rounded-card shadow-[inset_0_0_0_1px_var(--line)]" />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {visible.map((c) => (
            <li key={c.id} className="flex min-h-12 flex-wrap items-center gap-x-3 gap-y-1 px-4 py-2">
              <span className={c.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{c.name}</span>
              {temperatureText(c.minTempC, c.maxTempC) && <span className="text-[12.5px] tabular-nums text-ink-3">{temperatureText(c.minTempC, c.maxTempC)}</span>}
              {c.coldChain && <Badge tint="blue">Cold chain</Badge>}
              {!c.active && <Badge tint="slate">Inactive</Badge>}
              <Button variant="ghost" size="sm" className="ml-auto" onClick={() => onEdit(c)} aria-label={`Edit ${c.name}`}>
                Edit
              </Button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
