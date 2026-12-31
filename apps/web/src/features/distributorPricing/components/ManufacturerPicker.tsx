"use client";

import { useState } from "react";
import { Button, Field, Icon, Input } from "@marunthagam/ui";
import { useManufacturers } from "@/features/catalog/queries";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";

export type PickedManufacturer = { id: string; name: string } | null;

/** Search-and-pick one active manufacturer or marketer. */
export function ManufacturerPicker({ value, onChange, error, locked }: { value: PickedManufacturer; onChange: (v: PickedManufacturer) => void; error?: string; locked?: boolean }) {
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const results = useManufacturers({ q, active: true }, 0);
  const list = q && !value ? (results.data?.items ?? []) : [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  return (
    <Field label="Manufacturer" error={error} required>
      {value ? (
        <div className="flex h-9 items-center justify-between gap-2 rounded-ctl px-3 text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid="mfr-picked">
          <span className="truncate">{value.name}</span>
          {!locked && <Button type="button" variant="ghost" size="sm" onClick={() => onChange(null)}>Change</Button>}
        </div>
      ) : (
        <div className="flex flex-col gap-1">
          <div className="relative flex items-center">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search a manufacturer" aria-label="Search manufacturers" className="pl-9" data-testid="mfr-search" />
          </div>
          {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
          {q && !results.isPending && list.length === 0 && <p className="text-[12.5px] text-ink-3">No manufacturer matches.</p>}
          {list.length > 0 && (
            <ul className="max-h-40 divide-y divide-line overflow-auto rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]" data-testid="mfr-results">
              {list.map((m) => (
                <li key={m.id}>
                  <Button type="button" variant="ghost" className="h-auto w-full justify-start rounded-none px-3 py-2 text-left text-[13.5px] font-normal" onClick={() => onChange({ id: m.id ?? "", name: m.name ?? "" })}>{m.name}</Button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </Field>
  );
}
