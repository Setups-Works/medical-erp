"use client";

import { useRef } from "react";
import { Field, Input, Skeleton, cn } from "@marunthagam/ui";
import { SetupFix, type SetupNeed } from "@/components/SetupFix";
import { MIN_SEARCH } from "@/features/catalog/utils";

export type GrnHit = { id: string; title: string; code?: string; detail?: string; /** Why it can't be added (shown under it, dimmed). Picking it still calls onPick so the screen can explain. */ blocked?: string };

type Props = {
  label: string;
  hint?: string;
  placeholder: string;
  testId: string;
  /** What is typed in the box. The screen owns it, debounces it and runs the search. */
  text: string;
  onTextChange: (text: string) => void;
  /** undefined until the first answer; only shown when a search term is active. */
  hits: GrnHit[] | undefined;
  searching: boolean;
  /** True when the typed text is long enough to have been searched. */
  active: boolean;
  error?: string | null;
  emptyText: string;
  /** What to offer to add when nothing matches. */
  emptyAdd?: SetupNeed;
  onPick: (id: string) => void;
  disabled?: boolean;
  required?: boolean;
  fieldError?: string;
  inputRef?: React.Ref<HTMLInputElement>;
};

/**
 * Search-and-pick against an API search (suppliers, medicines): type 2+ letters, ↓ moves into the results, ↑ ↓ move between
 * them, Enter picks (Enter in the box picks the first result), ↑ on the first result returns to the box, Esc
 * clears. A result that can't be added says why when it is picked. The screen decides what picking means.
 */
export function GrnPicker({ label, hint, placeholder, testId, text, onTextChange, hits, searching, active, error, emptyText, emptyAdd, onPick, disabled, required, fieldError, inputRef }: Props) {
  const list = useRef<HTMLUListElement>(null);
  const input = useRef<HTMLInputElement | null>(null);
  const tooShort = text.trim().length > 0 && text.trim().length < MIN_SEARCH;
  const buttons = () => Array.from(list.current?.querySelectorAll<HTMLButtonElement>("button:not(:disabled)") ?? []);
  const first = hits?.[0];
  const setRef = (node: HTMLInputElement | null) => {
    input.current = node;
    if (typeof inputRef === "function") inputRef(node);
    else if (inputRef) (inputRef as React.MutableRefObject<HTMLInputElement | null>).current = node;
  };

  return (
    <div className="flex flex-col gap-2" data-testid={testId}>
      <Field label={label} hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : hint} error={fieldError} required={required}>
        <Input
          ref={setRef}
          type="search"
          value={text}
          onChange={(e) => onTextChange(e.target.value)}
          placeholder={placeholder}
          autoComplete="off"
          disabled={disabled}
          data-testid={`${testId}-search`}
          onKeyDown={(e) => {
            if (e.key === "ArrowDown") {
              e.preventDefault();
              buttons()[0]?.focus();
            } else if (e.key === "Enter") {
              e.preventDefault();
              if (first) onPick(first.id);
            } else if (e.key === "Escape" && text) {
              e.preventDefault();
              e.stopPropagation();
              onTextChange("");
            }
          }}
        />
      </Field>
      {active &&
        (error ? (
          <p role="alert" className="text-[12.5px] text-critical">
            {error}
          </p>
        ) : hits === undefined ? (
          <Skeleton className="h-12" />
        ) : hits.length === 0 ? (
          <div className="flex flex-wrap items-center gap-x-3 gap-y-2 text-[13px] text-ink-3">
            <p>{emptyText}</p>
            {emptyAdd && <SetupFix need={emptyAdd} />}
          </div>
        ) : (
          <ul
            ref={list}
            aria-label={`${label}: matches`}
            className={cn("flex max-h-72 flex-col divide-y divide-line overflow-y-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]", searching && "opacity-70")}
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
            {hits.map((h) => (
              <li key={h.id}>
                <button
                  type="button"
                  onClick={() => onPick(h.id)}
                  className={cn("flex min-h-10 w-full flex-col gap-0.5 px-4 py-2 text-left hover:bg-hover focus-visible:bg-hover focus-visible:outline-none", h.blocked && "opacity-60")}
                >
                  <span className="text-[13.5px] font-medium text-ink">
                    {h.title} {h.code && <span className="font-mono text-[12px] font-normal text-ink-4">{h.code}</span>}
                  </span>
                  {h.detail && <span className="text-[12.5px] text-ink-3">{h.detail}</span>}
                  {h.blocked && <span className="text-[12px] text-ink-3">{h.blocked}</span>}
                </button>
              </li>
            ))}
          </ul>
        ))}
    </div>
  );
}
