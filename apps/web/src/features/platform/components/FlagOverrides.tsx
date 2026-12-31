"use client";

import { useState } from "react";
import type { PlatformTenant } from "@marunthagam/api-client";
import { Badge, Button, Callout, SearchInput, Skeleton, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useClearOverride, useFlagOverrides, useSetOverride, useTenantSearch } from "../queries";

/** The businesses with their own setting for one flag, and a search to add one. */
export function FlagOverrides({ code, canManage }: { code: string; canManage: boolean }) {
  const overrides = useFlagOverrides(code, true);
  const set = useSetOverride();
  const clear = useClearOverride();
  const [q, setQ] = useState("");
  const search = useTenantSearch(q.trim(), canManage && q.trim().length >= 2);
  const items = overrides.data?.items ?? [];
  const found: PlatformTenant[] = search.data?.items ?? [];
  const error = set.error ?? clear.error;

  return (
    <div className="flex flex-col gap-2" data-testid={`overrides-${code}`}>
      <h3 className="text-[13px] font-medium text-ink">Businesses set separately</h3>
      {overrides.isPending ? (
        <Skeleton className="h-10" />
      ) : overrides.isError ? (
        <Callout tone="critical">{problemMessage(overrides.error, "Couldn't load the businesses.")}</Callout>
      ) : items.length === 0 ? (
        <p className="text-[12.5px] text-ink-3">None. Every business follows the flag.</p>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {items.map((o) => (
            <li key={o.tenantId} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-3 py-2" data-testid="override-row">
              <span className="min-w-0 flex-1 truncate text-[13px] text-ink">
                {o.tenantName} <span className="font-mono text-[12px] text-ink-3">{o.tenantCode}</span>
              </span>
              <Badge tint={o.enabled ? "green" : "slate"}>{o.enabled ? "On" : "Off"}</Badge>
              <span className="text-[12px] text-ink-3">{formatDate(o.setAt)}</span>
              {canManage && (
                <Button variant="ghost" size="sm" disabled={clear.isPending} onClick={() => clear.mutate({ code, tenantId: o.tenantId ?? "" })} aria-label={`Remove the setting for ${o.tenantName}`}>
                  Remove
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {canManage && (
        <div className="flex flex-col gap-2">
          <SearchInput value={q} onChange={setQ} placeholder="Find a business by name or code" label="Find a business" slashToFocus={false} data-testid={`override-search-${code}`} />
          {found.length > 0 && (
            <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
              {found.map((t) => (
                <li key={t.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-3 py-2">
                  <span className="min-w-0 flex-1 truncate text-[13px] text-ink">
                    {t.name} <span className="font-mono text-[12px] text-ink-3">{t.code}</span>
                  </span>
                  <Button variant="outline" size="sm" disabled={set.isPending} onClick={() => set.mutate({ code, tenantId: t.id ?? "", enabled: true })} aria-label={`Turn on for ${t.name}`}>
                    Turn on
                  </Button>
                  <Button variant="outline" size="sm" disabled={set.isPending} onClick={() => set.mutate({ code, tenantId: t.id ?? "", enabled: false })} aria-label={`Turn off for ${t.name}`}>
                    Turn off
                  </Button>
                </li>
              ))}
            </ul>
          )}
          {error && <Callout tone="critical">{problemMessage(error, "Couldn't save that.")}</Callout>}
        </div>
      )}
    </div>
  );
}
