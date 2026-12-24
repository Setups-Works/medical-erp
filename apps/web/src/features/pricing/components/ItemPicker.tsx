"use client";

import { useState } from "react";
import { Button, Field, Icon, Input } from "@marunthagam/ui";
import { useItems } from "@/features/catalog/queries";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";

export type Picked = { id: string; name: string } | null;

/** Search-and-pick one active medicine. `locked` shows the choice without a Change button (a saved scheme's scope is fixed). */
export function ItemPicker({ label, value, onChange, error, required, optional, hint, locked, testId }: { label: string; value: Picked; onChange: (v: Picked) => void; error?: string; required?: boolean; optional?: boolean; hint?: string; locked?: boolean; testId: string }) {
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const results = useItems({ q, status: "ACTIVE" }, 0);
  const list = q && !value ? (results.data?.items ?? []) : [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  return (
    <Field label={label} error={error} required={required} optional={optional} hint={hint}>
      {value ? (
        <div className="flex h-9 items-center justify-between gap-2 rounded-ctl px-3 text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid={`${testId}-picked`}>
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
            <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search a medicine by name or code" aria-label={`Search medicines for ${label}`} className="pl-9" data-testid={`${testId}-search`} />
          </div>
          {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
          {q && !results.isPending && list.length === 0 && <p className="text-[12.5px] text-ink-3">No medicine matches.</p>}
          {list.length > 0 && (
            <ul className="max-h-40 divide-y divide-line overflow-auto rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]" data-testid={`${testId}-results`}>
              {list.map((i) => (
                <li key={i.id}>
                  <Button type="button" variant="ghost" className="h-auto w-full justify-between rounded-none px-3 py-2 text-left text-[13.5px] font-normal" onClick={() => onChange({ id: i.id ?? "", name: i.name ?? "" })}>
                    <span className="truncate">{i.name}</span>
                    {i.code && <span className="font-mono text-[12px] text-ink-3">{i.code}</span>}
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
