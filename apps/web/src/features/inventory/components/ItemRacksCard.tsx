"use client";

import { useState } from "react";
import { Button, Callout, Card, Select } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useActiveRacks, useItemRacks, usePlaceItems, useTakeOffRack } from "../queries";
import { RACK_MANAGE, RACK_VIEW } from "../utils";

/** Where one medicine is kept, branch by branch, and (with catalog.rack.manage) choosing another rack for it. */
export function ItemRacksCard({ itemId, canChange }: { itemId: string; canChange: boolean }) {
  const permissions = usePermissions();
  const canView = permissions.has(RACK_VIEW);
  const canManage = canChange && permissions.has(RACK_MANAGE);
  const places = useItemRacks(itemId, canView);
  const racks = useActiveRacks(canView && canManage);
  const place = usePlaceItems();
  const takeOff = useTakeOffRack();
  const [rackId, setRackId] = useState("");
  const rows = places.data?.items ?? [];
  const failure = place.error ?? takeOff.error;
  // An API without racks per medicine, or a refusal, leaves the page as it was.
  if (!canView || places.isError || places.isPending) return null;
  return (
    <Card className="flex flex-col gap-3" data-testid="item-racks">
      <h2 className="text-[13.5px] font-medium text-ink">Where it is kept</h2>
      {rows.length === 0 ? (
        <p className="text-[13px] text-ink-3">No rack set yet.</p>
      ) : (
        <ul className="flex flex-col gap-1">
          {rows.map((r) => (
            <li key={r.branchId} className="flex items-center gap-2 text-[13px] text-ink">
              <span className="min-w-0 flex-1 truncate">
                <span className="font-mono font-medium">{r.rackCode}</span> {`${r.rackName} · ${r.branchName}`}
              </span>
              {canManage && (
                <Button variant="ghost" size="sm" disabled={takeOff.isPending} onClick={() => takeOff.mutate({ id: r.rackId ?? "", itemId })} aria-label={`Take off rack ${r.rackCode}`}>
                  Take off
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {canManage && (racks.data?.items ?? []).length > 0 && (
        <div className="flex flex-col gap-2 sm:flex-row">
          <Select value={rackId} onValueChange={setRackId} aria-label="Rack" placeholder="Choose a rack" className="sm:w-72" options={(racks.data?.items ?? []).map((r) => ({ value: r.id ?? "", label: `${r.code} · ${r.name} · ${r.branchName}` }))} data-testid="item-rack-select" />
          <Button variant="outline" disabled={!rackId} loading={place.isPending} onClick={() => place.mutate({ id: rackId, itemIds: [itemId] }, { onSuccess: () => setRackId("") })} data-testid="item-rack-save">
            Put here
          </Button>
        </div>
      )}
      {failure && <Callout tone="critical">{problemMessage(failure, "Couldn’t change the rack.")}</Callout>}
    </Card>
  );
}
