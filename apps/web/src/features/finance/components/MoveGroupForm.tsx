"use client";

import { useState } from "react";
import { Button, Callout, Field, Select } from "@marunthagam/ui";
import type { LedgerGroup } from "@marunthagam/api-client";
import { useMoveGroup } from "@/features/onboarding/booksQueries";
import { problemMessage } from "@/lib/problem";

/** The groups one of your own may sit under: the same kind (so earlier reports stay the same), never itself or below itself. */
export function parentsFor(group: LedgerGroup, groups: LedgerGroup[]): LedgerGroup[] {
  const below = new Set([group.id]);
  for (let grew = true; grew; ) {
    const more = groups.filter((g) => !below.has(g.id) && g.parentId && below.has(g.parentId));
    more.forEach((g) => below.add(g.id));
    grew = more.length > 0;
  }
  return groups.filter((g) => !below.has(g.id) && g.nature === group.nature && g.affectsGrossProfit === group.affectsGrossProfit);
}

/** Puts a ledger group of your own under another group (ACX-14). */
export function MoveGroupForm({ group, groups, onDone }: { group: LedgerGroup; groups: LedgerGroup[]; onDone: () => void }) {
  const move = useMoveGroup();
  const [parentId, setParentId] = useState(group.parentId ?? "");
  const [error, setError] = useState<string>();
  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={(e) => {
        e.preventDefault();
        if (!parentId) return setError("Choose the group it sits under.");
        move.mutate({ id: group.id ?? "", parentId }, { onSuccess: onDone });
      }}
    >
      {move.isError && <Callout tone="critical">{problemMessage(move.error, "Couldn't move the group.")}</Callout>}
      <Field label="Sits under" error={error} hint="Only groups of the same kind are listed, so earlier reports stay the same." required>
        <Select value={parentId} onValueChange={(v) => { setParentId(v); setError(undefined); }} options={parentsFor(group, groups).map((g) => ({ value: g.id ?? "", label: g.name ?? "" }))} placeholder="Choose a group" />
      </Field>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>Cancel</Button>
        <Button type="submit" size="sm" loading={move.isPending} data-testid="group-move-save">Move</Button>
      </div>
    </form>
  );
}
