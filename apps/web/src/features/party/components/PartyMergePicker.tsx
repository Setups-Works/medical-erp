"use client";

import { useState } from "react";
import type { PartyMergeCandidate } from "@marunthagam/api-client";
import { Button } from "@marunthagam/ui";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { problemMessage } from "@/lib/problem";
import { usePartyMergeCandidates } from "../mergeQueries";
import { kindWord, partyFacts } from "../mergeUtils";

type Props = {
  /** Visible label, e.g. "Keep this one". */
  label: string;
  hint: string;
  testId: string;
  kind: string;
  chosen: PartyMergeCandidate | null;
  /** The party picked in the other box: it can't be picked here too. */
  otherId: string | undefined;
  onChoose: (party: PartyMergeCandidate) => void;
  onClear: () => void;
};

const blockReason = (p: PartyMergeCandidate, otherId: string | undefined): string | undefined => {
  if (p.id === otherId) return "Already chosen in the other box.";
  if (p.active === false) return "Inactive parties can’t be merged.";
  return undefined;
};

/**
 * Finds one party of the chosen kind by name, code, GSTIN or phone and picks it (`SearchPicker`). A picked party shows as a card with "Change".
 */
export function PartyMergePicker({ label, hint, testId, kind, chosen, otherId, onChoose, onClear }: Props) {
  const [text, setText] = useState("");
  const list = usePartyMergeCandidates(kind, text);
  const rows = list.data?.items;

  if (chosen) {
    return (
      <div className="flex flex-col gap-1.5" data-testid={testId}>
        <span className="text-[13px] font-medium text-ink">{label}</span>
        <div className="flex items-start justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]">
          <div className="min-w-0">
            <p className="break-words text-[13.5px] font-medium text-ink" data-testid={`${testId}-name`}>
              {chosen.name}
            </p>
            <p className="mt-0.5 break-words text-[12.5px] text-ink-3" data-testid={`${testId}-facts`}>
              {partyFacts(chosen) || "No code or GSTIN yet"}
            </p>
          </div>
          <Button type="button" variant="outline" size="sm" onClick={onClear} data-testid={`${testId}-change`}>
            Change
          </Button>
        </div>
      </div>
    );
  }

  return (
    <SearchPicker
      label={label}
      hint={hint}
      placeholder="Search name, code, GSTIN or phone"
      testId={testId}
      text={text}
      onTextChange={setText}
      hits={rows?.map((p) => ({ id: p.id ?? "", title: p.name ?? "", code: p.code, detail: [p.city, p.gstin ? `GSTIN ${p.gstin}` : undefined].filter(Boolean).join(" · ") || "—", blocked: blockReason(p, otherId) }))}
      searching={list.isFetching}
      browse={list.browse}
      error={list.isError ? problemMessage(list.error, "Couldn’t search the parties.") : null}
      emptyText={`No ${kindWord(kind)} matches. Try another name, code or GSTIN.`}
      onPick={(id) => {
        const party = rows?.find((r) => r.id === id);
        if (party && !blockReason(party, otherId)) onChoose(party);
      }}
    />
  );
}
