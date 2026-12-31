"use client";

import { useState } from "react";
import { Button, Input } from "@marunthagam/ui";
import { toast } from "sonner";
import { problemMessage } from "@/lib/problem";
import { useListItem, useListings, useUnlistItem } from "../queries";
import { ItemPicker } from "./ItemPicker";

/** The medicines a marketplace knows, under its own codes: orders match on them and their stock is sent. */
export function Listings({ code, canManage }: { code: string; canManage: boolean }) {
  const listed = useListings(code);
  const add = useListItem(code);
  const remove = useUnlistItem(code);
  const [item, setItem] = useState<{ id: string; name: string } | null>(null);
  const [sku, setSku] = useState("");
  const fail = (e: unknown) => toast.error(problemMessage(e));
  return (
    <div className="flex flex-col gap-2">
      <p className="font-medium text-ink">Listed medicines</p>
      {(listed.data ?? []).map((l) => (
        <p key={l.itemId} className="flex items-center justify-between gap-2"><span>{l.externalSku} · {l.itemName}</span>
          {canManage && <Button variant="ghost" size="sm" onClick={() => remove.mutateAsync(l.itemId ?? "").catch(fail)} aria-label={`Remove ${l.externalSku}`}>Remove</Button>}
        </p>
      ))}
      {canManage && (
        <>
          <ItemPicker label={`Medicine to list on ${code}`} chosen={item?.name} testId={`list-item-${code}`} onPick={(id, name) => setItem({ id, name })} />
          <div className="flex gap-2">
            <Input aria-label={`Channel code on ${code}`} placeholder="Channel’s own code" value={sku} maxLength={80} onChange={(e) => setSku(e.target.value)} />
            <Button variant="outline" disabled={!item || !sku.trim()} loading={add.isPending}
              onClick={() => add.mutateAsync({ itemId: item!.id, externalSku: sku.trim() }).then(() => { setItem(null); setSku(""); }).catch(fail)}>List</Button>
          </div>
        </>
      )}
    </div>
  );
}
