"use client";

import { useState } from "react";
import { Button, Input } from "@marunthagam/ui";
import { useMedicineSearch } from "../queries";

/** Finds a medicine of the business by name, salt or barcode. */
export function ItemPicker({ label, chosen, onPick, testId }: { label: string; chosen?: string; onPick: (id: string, name: string) => void; testId: string }) {
  const [q, setQ] = useState("");
  const found = useMedicineSearch(q);
  const items = found.data?.items ?? [];
  return (
    <div className="flex flex-col gap-1">
      <Input aria-label={label} placeholder={chosen || "Search medicine (3 letters)"} value={q} onChange={(e) => setQ(e.target.value)} data-testid={testId} />
      {q.trim().length >= 3 && items.length > 0 && (
        <ul className="flex flex-col rounded-ctl border border-line">
          {items.slice(0, 6).map((i) => (
            <li key={i.id}>
              <Button type="button" variant="ghost" size="sm" className="w-full justify-start" onClick={() => { onPick(i.id ?? "", i.name ?? ""); setQ(""); }}>{i.name}</Button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
