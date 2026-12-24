"use client";

import { useState } from "react";
import { Button, Callout, Dialog, DialogContent } from "@marunthagam/ui";
import { useItems } from "@/features/catalog/queries";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useMatchOffer } from "../marketplaceQueries";

export type OfferRef = { id: string; name: string; detail: string };

/** Say which of our medicines a price list line is. Remembered for the distributor's next list. */
export function MatchOfferDialog({ offer, onClose }: { offer: OfferRef | null; onClose: () => void }) {
  return (
    <Dialog open={offer !== null} onOpenChange={(o) => !o && onClose()}>
      {offer && <MatchForm offer={offer} onClose={onClose} />}
    </Dialog>
  );
}

function MatchForm({ offer, onClose }: { offer: OfferRef; onClose: () => void }) {
  const match = useMatchOffer();
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useItems({ q, status: "ACTIVE" }, 0);
  return (
    <DialogContent
      title={`Which of your medicines is ${offer.name}?`}
      description={offer.detail || "Remembered for their next price list."}
      footer={
        <Button variant="outline" onClick={onClose} disabled={match.isPending}>
          Cancel
        </Button>
      }
    >
      <div className="flex flex-col gap-3">
        {match.isError && <Callout tone="critical">{problemMessage(match.error, "Couldn't match the medicine.")}</Callout>}
        <SearchPicker
          label="Your medicine"
          placeholder="Search by name or code"
          testId="offer-match"
          text={text}
          onTextChange={setText}
          hits={hits.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: [i.packLabel, i.manufacturerName].filter(Boolean).join(" · ") }))}
          searching={hits.isFetching}
          active={Boolean(q)}
          error={hits.isError ? problemMessage(hits.error, "Couldn't search your medicines.") : null}
          emptyText="None of your medicines match. Add it under Medicines first."
          disabled={match.isPending}
          onPick={(itemId) => match.mutate({ id: offer.id, itemId }, { onSuccess: onClose })}
        />
      </div>
    </DialogContent>
  );
}
