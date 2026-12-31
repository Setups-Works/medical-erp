"use client";

import { useState } from "react";
import type { ColdChainItem } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Input, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useColdChainItems } from "../queries";
import { temperatureText } from "../utils";

/**
 * Cold-chain medicines (INV-14): every medicine whose storage condition is flagged cold chain, with the temperature it
 * must be kept at, so the pharmacy can check its fridge list. Search by name or code; inactive medicines can be shown.
 * Stock on hand and the goods-receipt check come with the inventory and purchase reports.
 */
export function ColdChainItems() {
  const [q, setQ] = useState("");
  const [includeInactive, setIncludeInactive] = useState(false);
  const [page, setPage] = useState(0);
  const term = q.trim();
  const list = useColdChainItems({ q: term.length >= 2 ? term : undefined, includeInactive: includeInactive || undefined }, page);
  const rows: ColdChainItem[] = list.data?.items ?? [];
  const total = list.data?.total ?? 0;
  const pages = list.data?.totalPages ?? 0;

  return (
    <section className="flex min-w-0 flex-col gap-3" data-testid="cold-chain-items" aria-label="Cold-chain medicines">
      <div className="flex flex-wrap items-center gap-3">
        <h2 className="text-[13.5px] font-medium text-ink">Cold-chain medicines</h2>
        <Input
          type="search"
          aria-label="Search cold-chain medicines"
          placeholder="Search by name or code"
          className="max-w-64"
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
            setPage(0);
          }}
        />
        <label className="flex cursor-pointer items-center gap-2 text-[13px] text-ink-3">
          <input
            type="checkbox"
            checked={includeInactive}
            onChange={(e) => {
              setIncludeInactive(e.target.checked);
              setPage(0);
            }}
          />
          Show inactive
        </label>
      </div>
      {list.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void list.refetch()}>Try again</Button>}>
          {problemMessage(list.error, "Couldn't load the cold-chain medicines.")}
        </Callout>
      ) : list.isPending ? (
        <Skeleton className="h-24 rounded-card" />
      ) : rows.length === 0 ? (
        <EmptyState title="No cold-chain medicines. Choose a cold-chain storage condition on a medicine to list it here." className="rounded-card shadow-[inset_0_0_0_1px_var(--line)]" />
      ) : (
        <>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
            {rows.map((r) => (
              <li key={r.id} className="flex min-h-12 flex-wrap items-center gap-x-3 gap-y-1 px-4 py-2">
                <span className={r.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{r.name}</span>
                {r.code && <span className="font-mono text-[12.5px] text-ink-3">{r.code}</span>}
                {r.manufacturerName && <span className="text-[12.5px] text-ink-3">{r.manufacturerName}</span>}
                <Badge tint="blue">{r.storageName}</Badge>
                {temperatureText(r.minTempC, r.maxTempC) && <span className="text-[12.5px] tabular-nums text-ink-3">{temperatureText(r.minTempC, r.maxTempC)}</span>}
                {!r.active && <Badge tint="slate">Inactive</Badge>}
              </li>
            ))}
          </ul>
          <div className="flex items-center justify-between text-[12.5px] text-ink-3">
            <span>{total} medicine{total === 1 ? "" : "s"}</span>
            {pages > 1 && (
              <span className="flex items-center gap-2">
                <Button variant="ghost" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
                Page {page + 1} of {pages}
                <Button variant="ghost" size="sm" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>Next</Button>
              </span>
            )}
          </div>
        </>
      )}
    </section>
  );
}
