"use client";

import { useState } from "react";
import type { DeviceOptions, PrinterProfile } from "@marunthagam/api-client";
import { Badge, Button, Callout, Sheet, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { usePrinterProfiles } from "../queries";
import { describeProfile } from "../utils";
import { PrinterProfileForm } from "./PrinterProfileForm";

/** How each branch prints a bill: paper size, copies, auto cut (DSK-03). Add and edit in a drawer; nothing is deleted. */
export function PrinterProfilesCard({ options, canManage = true }: { options: DeviceOptions; canManage?: boolean }) {
  const profiles = usePrinterProfiles();
  const [editing, setEditing] = useState<PrinterProfile | "new" | null>(null);
  const list = profiles.data?.items ?? [];
  const hasBranches = (options.branches?.length ?? 0) > 0;
  const close = () => setEditing(null);

  return (
    <section className="flex flex-col gap-3" aria-labelledby="printer-profiles-title" data-testid="printer-profiles">
      <div className="flex items-center justify-between gap-2">
        <div>
          <h2 id="printer-profiles-title" className="text-[14px] font-medium text-ink">
            Printer profiles
          </h2>
          <p className="text-[12.5px] text-ink-3">The paper and copies a branch prints its bills with.</p>
        </div>
        {canManage && (
          <Button variant="outline" size="sm" disabled={!hasBranches} onClick={() => setEditing("new")} data-testid="printer-profile-add">
            Add printer profile
          </Button>
        )}
      </div>

      {profiles.isPending ? (
        <Skeleton className="h-14 w-full" />
      ) : profiles.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void profiles.refetch()}>Try again</Button>}>
          {problemMessage(profiles.error, "Couldn't load the printer profiles.")}
        </Callout>
      ) : list.length === 0 ? (
        <p className="rounded-tile px-4 py-3 text-[13.5px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="printer-profile-empty">
          No printer profiles yet. Add one for each kind of paper you print bills on.
        </p>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="printer-profile-list">
          {list.map((p) => (
            <li key={p.id} className="flex items-center gap-3 px-4 py-3" data-testid="printer-profile-row">
              <div className="min-w-0 flex-1">
                <p className="flex flex-wrap items-center gap-2 text-[14px] font-medium text-ink">
                  {p.name}
                  {!p.active && <Badge tint="slate">Inactive</Badge>}
                </p>
                <p className="truncate text-[12.5px] text-ink-3">
                  {p.branchName} · {describeProfile(p)}
                </p>
              </div>
              {canManage && (
                <Button variant="ghost" size="sm" onClick={() => setEditing(p)} aria-label={`Edit ${p.name}`}>
                  Edit
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}

      <Sheet open={editing !== null} onOpenChange={(o) => !o && close()} title={editing && editing !== "new" ? "Edit printer profile" : "Add a printer profile"}>
        {editing !== null && (
          <PrinterProfileForm
            key={editing === "new" ? "new" : editing.id}
            profile={editing === "new" ? undefined : editing}
            options={options}
            onDone={close}
            onReload={() => {
              void profiles.refetch();
              close();
            }}
          />
        )}
      </Sheet>
    </section>
  );
}
