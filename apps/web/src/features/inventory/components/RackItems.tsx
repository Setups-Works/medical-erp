"use client";

import { useState } from "react";
import type { Rack } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Pagination, Skeleton } from "@marunthagam/ui";
import { ItemPicker, type PickedItem } from "@/features/catalog/components/ItemPicker";
import { problemMessage } from "@/lib/problem";
import { RACK_ITEMS_MAX, RACK_PAGE_SIZE, usePlaceItems, useRackItems, useTakeOffRack } from "../queries";

/**
 * The medicines kept on one rack. With catalog.rack.manage: pick several, then put them here in one go (one kept on another
 * rack of the branch moves), or take one off. An inactive rack takes no medicines.
 */
export function RackItems({ rack, canManage }: { rack: Rack; canManage: boolean }) {
  const id = rack.id ?? "";
  const [page, setPage] = useState(0);
  const kept = useRackItems(id, page);
  const place = usePlaceItems();
  const takeOff = useTakeOffRack();
  const [chosen, setChosen] = useState<PickedItem[]>([]);
  const rows = kept.data?.items ?? [];
  const failure = place.error ?? takeOff.error;
  const add = (item: PickedItem | null) => {
    if (item && chosen.length < RACK_ITEMS_MAX && !chosen.some((c) => c.id === item.id)) setChosen([...chosen, item]);
  };
  return (
    <div className="flex flex-col gap-4" data-testid="rack-items">
      <p className="text-[13px] text-ink-2">{`${rack.name} · ${rack.branchName}`}</p>
      {canManage && rack.active && (
        <div className="flex flex-col gap-2">
          <Field label="Add medicines" hint="Pick as many as you need, then save. A medicine has one rack in each branch, so one kept elsewhere moves here.">
            <ItemPicker value={null} onChange={add} testId="rack-item" />
          </Field>
          {chosen.length > 0 && (
            <>
              <ul className="flex flex-col gap-1" aria-label="Medicines to put here" data-testid="rack-chosen">
                {chosen.map((c) => (
                  <li key={c.id} className="flex items-center justify-between gap-2 text-[13px] text-ink">
                    <span className="min-w-0 truncate">{c.name}</span>
                    <Button variant="ghost" size="sm" aria-label={`Leave out ${c.name}`} onClick={() => setChosen(chosen.filter((x) => x.id !== c.id))}>
                      Leave out
                    </Button>
                  </li>
                ))}
              </ul>
              <Button className="self-start" loading={place.isPending} onClick={() => place.mutate({ id, itemIds: chosen.map((c) => c.id) }, { onSuccess: () => { setChosen([]); setPage(0); } })} data-testid="rack-place">
                {`Put ${chosen.length} on ${rack.code}`}
              </Button>
            </>
          )}
        </div>
      )}
      {failure && <Callout tone="critical">{problemMessage(failure, "Couldn’t change this rack.")}</Callout>}
      {kept.isError ? (
        <Callout tone="critical">{problemMessage(kept.error, "Couldn’t load the medicines on this rack.")}</Callout>
      ) : kept.isPending ? (
        <Skeleton className="h-24" />
      ) : rows.length === 0 ? (
        <p className="text-[13px] text-ink-3" data-testid="rack-items-empty">No medicines on this rack yet.</p>
      ) : (
        <>
          <ul className="divide-y divide-line" aria-label="Medicines on this rack" data-testid="rack-items-list">
            {rows.map((r) => (
              <li key={r.itemId} className="flex items-center gap-2 py-1.5">
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-[13.5px] text-ink">{r.itemName}</span>
                  <span className="block font-mono text-[12px] text-ink-3">{r.itemCode}</span>
                </span>
                {!r.active && <Badge tint="slate">Inactive</Badge>}
                {canManage && (
                  <Button variant="ghost" size="sm" disabled={takeOff.isPending} aria-label={`Take ${r.itemName} off this rack`} onClick={() => takeOff.mutate({ id, itemId: r.itemId ?? "" })}>
                    Take off
                  </Button>
                )}
              </li>
            ))}
          </ul>
          <Pagination page={page} size={RACK_PAGE_SIZE} totalItems={kept.data.totalItems ?? 0} totalPages={kept.data.totalPages ?? 0} onPageChange={setPage} busy={kept.isFetching} noun="medicines" />
        </>
      )}
    </div>
  );
}
