"use client";

import { useState } from "react";
import { Button, Callout, EmptyState, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useDesktopReleases, useReleaseOptions } from "../queries";
import { ReleaseForm } from "./ReleaseForm";
import { ReleaseRow } from "./ReleaseRow";

/** Desktop app versions and their staged rollout (5 % then 25 % then everyone, as the API lists the stages). */
export function DesktopReleasesPanel({ canManage }: { canManage: boolean }) {
  const releases = useDesktopReleases();
  const options = useReleaseOptions();
  const [creating, setCreating] = useState(false);
  const items = releases.data?.items ?? [];
  const stages = options.data?.stages ?? [];

  return (
    <div className="flex flex-col gap-3 pt-3">
      <div className="flex items-center justify-between gap-3">
        <p className="text-[12.5px] text-ink-3">
          A new version starts as a draft that nobody gets. Move it on one stage at a time{stages.length > 0 ? ` (${stages.map((s) => `${s} %`).join(", ")})` : ""}; halt it if something goes wrong. Halting by crash rate isn&rsquo;t automatic yet.
        </p>
        {canManage && !creating && (
          <Button variant="outline" onClick={() => setCreating(true)} data-testid="release-new">
            List a version
          </Button>
        )}
      </div>
      {creating && <ReleaseForm channels={options.data?.channels ?? []} onDone={() => setCreating(false)} onCancel={() => setCreating(false)} />}
      {releases.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void releases.refetch()}>Try again</Button>}>
          {problemMessage(releases.error, "Couldn't load the desktop releases.")}
        </Callout>
      ) : releases.isPending ? (
        <Skeleton className="h-32" />
      ) : items.length === 0 ? (
        <EmptyState title="No desktop versions listed yet." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="release-list">
          {items.map((r) => (
            <li key={r.id} data-testid="release-row">
              <ReleaseRow release={r} canManage={canManage} />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
