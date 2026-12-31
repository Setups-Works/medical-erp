"use client";

import { useState, type ReactNode } from "react";
import { Badge, Button } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useMedicineSearch } from "../entryQueries";
import { SearchPicker } from "./SearchPicker";

export type Chosen = { itemId: string; itemName: string };

/** One of the supplier's item codes and the medicine it means: remembered, or picked here. Children show under the search while it has none. */
export function ImportCodeRow({ code, name, chosen, index, onChoose, children }: { code: string; name: string; chosen: Chosen | undefined; index: number; onChoose: (c: Chosen | undefined) => void; children?: ReactNode }) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const found = useMedicineSearch(q);

  return (
    <li className="flex flex-col gap-2 px-4 py-3" data-testid="import-code">
      <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
        <span className="font-mono text-[12.5px] text-ink-2">{code}</span>
        <span className="min-w-0 break-words text-[13.5px] text-ink">{name}</span>
        {chosen && <Badge tint="green">Matched</Badge>}
      </div>
      {chosen ? (
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-[13.5px] font-medium text-ink" data-testid="import-code-item">{chosen.itemName}</span>
          <Button type="button" variant="ghost" size="sm" onClick={() => onChoose(undefined)} aria-label={`Change the medicine for ${code}`}>
            Change
          </Button>
        </div>
      ) : (
        <SearchPicker
          label={`Medicine for ${code}`}
          placeholder="Search by name, code or barcode"
          testId={`import-code-${index}`}
          text={text}
          onTextChange={setText}
          hits={q ? found.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: i.manufacturerName })) : undefined}
          searching={found.isFetching}
          active={Boolean(q)}
          error={found.isError ? problemMessage(found.error, "Couldn't search the medicines.") : null}
          emptyText="No active medicine matches." emptyAdd="medicine"
          onPick={(id) => onChoose({ itemId: id, itemName: found.data?.items?.find((i) => i.id === id)?.name ?? "" })}
        />
      )}
      {!chosen && children}
    </li>
  );
}
