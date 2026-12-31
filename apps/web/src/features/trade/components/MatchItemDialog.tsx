"use client";

import { useState } from "react";
import type { TradeCatalogueItem } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useItems } from "@/features/catalog/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useMatchItem } from "../queries";

type Props = { connectionId: string; item: TradeCatalogueItem | null; onClose: () => void; onMatched: (item: TradeCatalogueItem) => void };

/** Say which of our medicines a distributor's medicine is. Remembered for the next order. */
export function MatchItemDialog({ item, ...rest }: Props) {
  return (
    <Dialog open={item !== null} onOpenChange={(o) => !o && rest.onClose()}>
      {item && <MatchForm item={item} {...rest} />}
    </Dialog>
  );
}

function MatchForm({ connectionId, item, onClose, onMatched }: Props & { item: TradeCatalogueItem }) {
  const canAdd = usePermissions().has("catalog.item.manage");
  const match = useMatchItem(connectionId);
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useItems({ q, status: "ACTIVE" }, 0);
  const save = (itemId?: string) =>
    match.mutate(
      { distributorItemId: item.distributorItemId ?? "", itemId },
      {
        onSuccess: (r) => {
          onMatched(r);
          onClose();
        },
      },
    );
  return (
    <DialogContent
      title={`Which of your medicines is ${item.name}?`}
      description={[item.packLabel, item.manufacturer, item.hsnCode && `HSN ${item.hsnCode}`].filter(Boolean).join(" · ") || "Choose yours, or add it."}
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={match.isPending}>
            Cancel
          </Button>
          {canAdd && (
            <Button loading={match.isPending} onClick={() => save()} data-testid="trade-match-add">
              Add it as a new medicine
            </Button>
          )}
        </>
      }
    >
      <div className="flex flex-col gap-3">
        {match.isError && <Callout tone="critical">{problemMessage(match.error, "Couldn't match the medicine.")}</Callout>}
        <SearchPicker
          label="Your medicine"
          placeholder="Search by name or code"
          testId="trade-match"
          text={text}
          onTextChange={setText}
          hits={hits.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: [i.packLabel, i.manufacturerName].filter(Boolean).join(" · ") }))}
          searching={hits.isFetching}
          active={Boolean(q)}
          error={hits.isError ? problemMessage(hits.error, "Couldn't search your medicines.") : null}
          emptyText="None of your medicines match." emptyAdd="medicine"
          disabled={match.isPending}
          onPick={(id) => save(id)}
        />
        {canAdd && <p className="text-[12.5px] text-ink-3">A new medicine takes their name, pack, manufacturer and HSN. Set its schedule under Medicines before you sell it.</p>}
      </div>
    </DialogContent>
  );
}
