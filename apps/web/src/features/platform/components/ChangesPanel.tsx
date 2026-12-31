"use client";

import { Callout, EmptyState, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { formatDateTime } from "@/features/reports/utils";
import { useChanges } from "../queries";

/** The last 50 changes made on this page: who, what, when. */
export function ChangesPanel() {
  const changes = useChanges();
  const items = changes.data?.items ?? [];
  return (
    <div className="pt-3">
      {changes.isError ? (
        <Callout tone="critical">{problemMessage(changes.error, "Couldn't load the changes.")}</Callout>
      ) : changes.isPending ? (
        <Skeleton className="h-32" />
      ) : items.length === 0 ? (
        <EmptyState title="No changes yet." />
      ) : (
        <ol className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="change-list">
          {items.map((c) => (
            <li key={c.id} className="px-4 py-3" data-testid="change-row">
              <p className="text-[13.5px] text-ink">{c.summary}</p>
              <p className="text-[12px] text-ink-3">
                <span className="font-mono">{formatDateTime(c.at)}</span> · {c.staffName}
              </p>
            </li>
          ))}
        </ol>
      )}
    </div>
  );
}
