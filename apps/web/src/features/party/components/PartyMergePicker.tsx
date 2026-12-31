"use client";

import { useRef, useState } from "react";
import type { PartyMergeCandidate } from "@marunthagam/api-client";
import { Badge, Button, Field, Input, Skeleton, cn } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { usePartyMergeCandidates } from "../mergeQueries";
import { MIN_SEARCH, kindWord, partyFacts, partySearchTerm } from "../mergeUtils";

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
 * Finds one party of the chosen kind by name, code, GSTIN or phone (2+ letters) and picks it. Keyboard like the
 * medicine picker: type, ↓ moves into the results, ↑ ↓ move between them, Enter picks (Enter in the box picks the first
 * one), ↑ on the first result returns to the box. A picked party shows as a card with "Change".
 */
export function PartyMergePicker({ label, hint, testId, kind, chosen, otherId, onChoose, onClear }: Props) {
  const [text, setText] = useState("");
  const q = partySearchTerm(useDebouncedValue(text));
  const results = usePartyMergeCandidates(kind, q);
  const list = useRef<HTMLUListElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const rows = results.data?.items ?? [];
  const tooShort = text.trim().length > 0 && text.trim().length < MIN_SEARCH;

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

  const buttons = () => Array.from(list.current?.querySelectorAll<HTMLButtonElement>("button:not(:disabled)") ?? []);
  const firstPickable = rows.find((r) => !blockReason(r, otherId));

  return (
    <div className="flex flex-col gap-2" data-testid={testId}>
      <Field label={label} hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : hint}>
        <Input
          ref={input}
          type="search"
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder="Search name, code, GSTIN or phone"
          autoComplete="off"
          data-testid={`${testId}-search`}
          onKeyDown={(e) => {
            if (e.key === "ArrowDown") {
              e.preventDefault();
              buttons()[0]?.focus();
            } else if (e.key === "Enter") {
              e.preventDefault();
              if (firstPickable) onChoose(firstPickable);
            }
          }}
        />
      </Field>
      {q &&
        (results.isError ? (
          <p role="alert" className="text-[12.5px] text-critical">
            {problemMessage(results.error, "Couldn’t search the parties.")}
          </p>
        ) : results.isPending ? (
          <Skeleton className="h-12" />
        ) : rows.length === 0 ? (
          <p className="text-[13px] text-ink-3">No {kindWord(kind)} matches. Try another name, code or GSTIN.</p>
        ) : (
          <ul
            ref={list}
            aria-label={`${label}: matches`}
            className={cn("flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]", results.isFetching && "opacity-70")}
            data-testid={`${testId}-results`}
            onKeyDown={(e) => {
              if (e.key !== "ArrowDown" && e.key !== "ArrowUp") return;
              e.preventDefault();
              const all = buttons();
              const at = all.indexOf(document.activeElement as HTMLButtonElement);
              if (e.key === "ArrowDown") all[Math.min(all.length - 1, at + 1)]?.focus();
              else if (at <= 0) input.current?.focus();
              else all[at - 1]?.focus();
            }}
          >
            {rows.map((p) => {
              const blocked = blockReason(p, otherId);
              return (
                <li key={p.id}>
                  <button
                    type="button"
                    disabled={Boolean(blocked)}
                    onClick={() => onChoose(p)}
                    className="flex w-full flex-col gap-0.5 px-4 py-2.5 text-left hover:bg-hover focus-visible:bg-hover focus-visible:outline-none disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    <span className="break-words text-[13.5px] font-medium text-ink">
                      {p.name} {p.code && <span className="font-mono text-[12px] font-normal text-ink-4">{p.code}</span>}
                    </span>
                    <span className="break-words text-[12.5px] text-ink-3">{[p.city, p.gstin ? `GSTIN ${p.gstin}` : undefined].filter(Boolean).join(" · ") || "—"}</span>
                    {blocked && (
                      <span className="flex items-center gap-1.5 text-[12px] text-ink-3">
                        {p.active === false && <Badge tint="slate">Inactive</Badge>}
                        {blocked}
                      </span>
                    )}
                  </button>
                </li>
              );
            })}
          </ul>
        ))}
    </div>
  );
}
