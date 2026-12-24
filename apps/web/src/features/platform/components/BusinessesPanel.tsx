"use client";

import { useState } from "react";
import { Callout, EmptyState, SearchInput, Select, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useReleaseOptions, useSetChannel, useTenantSearch } from "../queries";

/** Find a business and choose its release channel (Stable or Early access). The newest 20 show until you search. */
export function BusinessesPanel({ canManage }: { canManage: boolean }) {
  const [q, setQ] = useState("");
  const tenants = useTenantSearch(q.trim());
  const options = useReleaseOptions();
  const setChannel = useSetChannel();
  const items = tenants.data?.items ?? [];
  const channels = (options.data?.channels ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }));

  return (
    <div className="flex flex-col gap-3 pt-3">
      <SearchInput value={q} onChange={setQ} placeholder="Search by business name or code" label="Search businesses" slashToFocus={false} className="sm:w-[340px]" data-testid="tenant-search" />
      {setChannel.isError && <Callout tone="critical">{problemMessage(setChannel.error, "Couldn't change the channel.")}</Callout>}
      {tenants.isError ? (
        <Callout tone="critical">{problemMessage(tenants.error, "Couldn't load the businesses.")}</Callout>
      ) : tenants.isPending ? (
        <Skeleton className="h-32" />
      ) : items.length === 0 ? (
        <EmptyState title="No business matches." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="tenant-list">
          {items.map((t) => (
            <li key={t.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3" data-testid="tenant-row">
              <div className="min-w-0 flex-1 basis-56">
                <p className="truncate text-[13.5px] text-ink">{t.name}</p>
                <p className="font-mono text-[12px] text-ink-3">{t.code}</p>
              </div>
              <div className="w-[180px]">
                <Select
                  aria-label={`Release channel for ${t.name}`}
                  value={t.channel ?? "STABLE"}
                  disabled={!canManage || setChannel.isPending}
                  onValueChange={(channel) => setChannel.mutate({ tenantId: t.id ?? "", channel })}
                  options={channels}
                />
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
