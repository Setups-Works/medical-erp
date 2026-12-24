"use client";

import { useRef, useState } from "react";
import type { ItemSummary } from "@marunthagam/api-client";
import { Badge, Button, Field, Input, Skeleton, cn } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useItemPick } from "../queries";
import { MIN_SEARCH, mergeBlockReason, packText, scheduleBadge, searchTerm } from "../utils";

type Props = {
  /** Visible label, e.g. "Medicine to keep". */
  label: string;
  hint: string;
  testId: string;
  chosen: ItemSummary | null;
  /** The medicine picked in the other box: it can't be picked here too. */
  otherId: string | undefined;
  onChoose: (item: ItemSummary) => void;
  onClear: () => void;
  disabled?: boolean;
};

/**
 * Finds one active medicine by name, salt or code (2+ letters, the same search as the medicine list) and picks it.
 * Keyboard: type, ↓ moves into the results, ↑ ↓ move between them, Enter picks (Enter in the box picks the first one),
 * ↑ on the first result returns to the box. A picked medicine shows as a card with "Change".
 */
export function MedicinePicker({ label, hint, testId, chosen, otherId, onChoose, onClear, disabled }: Props) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const results = useItemPick(q);
  const list = useRef<HTMLUListElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const rows = results.data?.items ?? [];
  const tooShort = text.trim().length > 0 && text.trim().length < MIN_SEARCH;

  if (chosen) {
    const schedule = scheduleBadge(chosen);
    return (
      <div className="flex flex-col gap-1.5" data-testid={testId}>
        <span className="text-[13px] font-medium text-ink">{label}</span>
        <div className="flex items-start justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]">
          <div className="min-w-0">
            <p className="break-words text-[13.5px] font-medium text-ink" data-testid={`${testId}-name`}>
              {chosen.name}
            </p>
            <p className="mt-0.5 break-words text-[12.5px] text-ink-3">{[chosen.code, chosen.manufacturerName, chosen.dosageForm].filter(Boolean).join(" · ")}</p>
            <div className="mt-1.5">
              <Badge tint={schedule.tint}>{schedule.label}</Badge>
            </div>
          </div>
          <Button type="button" variant="outline" size="sm" onClick={onClear} disabled={disabled} data-testid={`${testId}-change`}>
            Change
          </Button>
        </div>
      </div>
    );
  }

  const buttons = () => Array.from(list.current?.querySelectorAll<HTMLButtonElement>("button:not(:disabled)") ?? []);
  const firstPickable = rows.find((r) => !mergeBlockReason(r, otherId, r.id));

  return (
    <div className="flex flex-col gap-2" data-testid={testId}>
      <Field label={label} hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : hint}>
        <Input
          ref={input}
          type="search"
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder="Search name, salt or code"
          autoComplete="off"
          disabled={disabled}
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
            {problemMessage(results.error, "Couldn’t search the medicines.")}
          </p>
        ) : results.isPending ? (
          <Skeleton className="h-12" />
        ) : rows.length === 0 ? (
          <p className="text-[13px] text-ink-3">No active medicine matches. Try another name or code.</p>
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
            {rows.map((item) => {
              const blocked = mergeBlockReason(item, otherId, item.id);
              const pack = [item.dosageForm, packText(item)].filter(Boolean).join(" · ");
              return (
                <li key={item.id}>
                  <button
                    type="button"
                    disabled={Boolean(blocked)}
                    onClick={() => onChoose(item)}
                    className="flex w-full flex-col gap-0.5 px-4 py-2.5 text-left hover:bg-hover focus-visible:bg-hover focus-visible:outline-none disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    <span className="text-[13.5px] font-medium text-ink">
                      {item.name} {item.code && <span className="font-mono text-[12px] font-normal text-ink-4">{item.code}</span>}
                    </span>
                    <span className="text-[12.5px] text-ink-3">{[item.manufacturerName, pack].filter(Boolean).join(" · ") || "—"}</span>
                    {blocked && <span className="text-[12px] text-ink-3">{blocked}</span>}
                  </button>
                </li>
              );
            })}
          </ul>
        ))}
    </div>
  );
}
