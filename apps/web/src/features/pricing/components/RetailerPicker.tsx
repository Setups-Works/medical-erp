"use client";

import { useState } from "react";
import { Button, Field, Icon, Input } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { MIN_SEARCH } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import type { Picked } from "./ItemPicker";

/** Search-and-pick one active retailer; empty means "every customer" (a general scheme). */
export function RetailerPicker({ value, onChange, error, locked }: { value: Picked; onChange: (v: Picked) => void; error?: string; locked?: boolean }) {
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const results = useCustomers({ q, type: "RETAILER", active: true }, 0);
  const list = q && !value ? (results.data?.items ?? []) : [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  return (
    <Field label="For retailer" error={error} hint={value ? undefined : "Leave empty for every customer. A retailer's own scheme replaces the general one."} optional>
      {value ? (
        <div className="flex h-9 items-center justify-between gap-2 rounded-ctl px-3 text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid="trade-party-picked">
          <span className="truncate">{value.name}</span>
          {!locked && (
            <Button type="button" variant="ghost" size="sm" onClick={() => onChange(null)}>
              Change
            </Button>
          )}
        </div>
      ) : (
        <div className="flex flex-col gap-1">
          <div className="relative flex items-center">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="All customers (search a retailer)" aria-label="Search retailers" className="pl-9" data-testid="trade-party-search" />
          </div>
          {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
          {q && !results.isPending && list.length === 0 && <p className="text-[12.5px] text-ink-3">No retailer matches.</p>}
          {list.length > 0 && (
            <ul className="max-h-40 divide-y divide-line overflow-auto rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]" data-testid="trade-party-results">
              {list.map((c) => (
                <li key={c.id}>
                  <Button type="button" variant="ghost" className="h-auto w-full justify-between rounded-none px-3 py-2 text-left text-[13.5px] font-normal" onClick={() => onChange({ id: c.id ?? "", name: c.name ?? "" })}>
                    <span className="truncate">{c.name}</span>
                    {c.code && <span className="font-mono text-[12px] text-ink-3">{c.code}</span>}
                  </Button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </Field>
  );
}
