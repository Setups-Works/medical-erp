"use client";

import { useState } from "react";
import type { Counter, DeviceOptions } from "@marunthagam/api-client";
import { Badge, Button, Callout, Sheet, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useCounters, usePrinterProfiles } from "../queries";
import { CounterForm } from "./CounterForm";

/** The billing counters of each branch, each with an optional default printer profile (DSK-03). Nothing is deleted. */
export function CountersCard({ options, canManage = true }: { options: DeviceOptions; canManage?: boolean }) {
  const counters = useCounters();
  const profiles = usePrinterProfiles();
  const [editing, setEditing] = useState<Counter | "new" | null>(null);
  const list = counters.data?.items ?? [];
  const hasBranches = (options.branches?.length ?? 0) > 0;
  const close = () => setEditing(null);

  return (
    <section className="flex flex-col gap-3" aria-labelledby="counters-title" data-testid="counters">
      <div className="flex items-center justify-between gap-2">
        <div>
          <h2 id="counters-title" className="text-[14px] font-medium text-ink">
            Counters
          </h2>
          <p className="text-[12.5px] text-ink-3">A billing point of a branch. Choose a counter for each device below and configure its POS line columns.</p>
        </div>
        {canManage && (
          <Button variant="outline" size="sm" disabled={!hasBranches} onClick={() => setEditing("new")} data-testid="counter-add">
            Add counter
          </Button>
        )}
      </div>

      {counters.isPending ? (
        <Skeleton className="h-14 w-full" />
      ) : counters.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void counters.refetch()}>Try again</Button>}>
          {problemMessage(counters.error, "Couldn't load the counters.")}
        </Callout>
      ) : list.length === 0 ? (
        <p className="rounded-tile px-4 py-3 text-[13.5px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="counter-empty">
          No counters yet. Add one for each place a bill is made, for example Counter 1.
        </p>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="counter-list">
          {list.map((c) => (
            <li key={c.id} className="flex items-center gap-3 px-4 py-3" data-testid="counter-row">
              <div className="min-w-0 flex-1">
                <p className="flex flex-wrap items-center gap-2 text-[14px] font-medium text-ink">
                  {c.name}
                  {!c.active && <Badge tint="slate">Inactive</Badge>}
                </p>
                <p className="truncate text-[12.5px] text-ink-3">
                  {c.branchName} · {c.printerProfileName ? `Prints with ${c.printerProfileName}` : "No printer profile"}
                  {c.hasCashDrawer ? " · Cash drawer" : ""}
                </p>
              </div>
              {canManage && (
                <Button variant="ghost" size="sm" onClick={() => setEditing(c)} aria-label={`Edit ${c.name}`}>
                  Edit
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}

      <Sheet open={editing !== null} onOpenChange={(o) => !o && close()} title={editing && editing !== "new" ? "Edit counter" : "Add a counter"}>
        {editing !== null && (
          <CounterForm
            key={editing === "new" ? "new" : editing.id}
            counter={editing === "new" ? undefined : editing}
            options={options}
            profiles={profiles.data?.items ?? []}
            onDone={close}
            onReload={() => {
              void Promise.all([counters.refetch(), profiles.refetch()]);
              close();
            }}
          />
        )}
      </Sheet>
    </section>
  );
}
