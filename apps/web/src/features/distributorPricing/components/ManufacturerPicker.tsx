"use client";

import { useState } from "react";
import { Button, Field } from "@marunthagam/ui";
import { useManufacturerPick } from "@/features/catalog/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { problemMessage } from "@/lib/problem";

export type PickedManufacturer = { id: string; name: string } | null;

/** Search-and-pick one active manufacturer or marketer. */
export function ManufacturerPicker({ value, onChange, error, locked }: { value: PickedManufacturer; onChange: (v: PickedManufacturer) => void; error?: string; locked?: boolean }) {
  const [text, setText] = useState("");
  const list = useManufacturerPick(text);
  if (!value) {
    return (
      <SearchPicker
        label="Manufacturer"
        placeholder="Search a manufacturer"
        testId="mfr"
        text={text}
        onTextChange={setText}
        hits={list.data?.items?.map((m) => ({ id: m.id ?? "", title: m.name ?? "" }))}
        searching={list.isFetching}
        browse={list.browse}
        error={list.isError ? problemMessage(list.error, "Couldn't load the manufacturers.") : null}
        emptyText="No manufacturer matches."
        fieldError={error}
        required
        onPick={(id) => {
          onChange({ id, name: list.data?.items?.find((m) => m.id === id)?.name ?? "" });
          setText("");
        }}
      />
    );
  }
  return (
    <Field label="Manufacturer" error={error} required>
      <div className="flex h-9 items-center justify-between gap-2 rounded-ctl px-3 text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid="mfr-picked">
        <span className="truncate">{value.name}</span>
        {!locked && <Button type="button" variant="ghost" size="sm" onClick={() => onChange(null)}>Change</Button>}
      </div>
    </Field>
  );
}
