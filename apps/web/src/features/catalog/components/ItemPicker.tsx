"use client";

import { useRef, useState } from "react";
import { Button, Input } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { pickableMedicines } from "../discontinued";
import { useItemPicker } from "../queries";
import { MIN_SEARCH, searchTerm } from "../utils";

export type PickedItem = { id: string; name: string };

type Props = {
  value: PickedItem | null;
  onChange: (value: PickedItem | null) => void;
  /** A medicine that can't be chosen here (the one being discontinued can't replace itself). */
  excludeId?: string;
  /** A discontinued medicine can still be picked (the banned / recalled list records one that is still on the shelf). */
  includeDiscontinued?: boolean;
  placeholder?: string;
  testId: string;
  /** Wired in by <Field>. */
  id?: string;
  "aria-invalid"?: boolean;
  "aria-describedby"?: string;
  "aria-required"?: boolean;
};

/**
 * Pick one active medicine that is not discontinued: type 2+ letters, the matches are listed under the box. Keyboard:
 * type, Enter picks the first match, ↓ / ↑ walk the matches, Enter or Space picks one. The list is inline (not a popup)
 * so it can't be clipped by the dialog. Medicines come from GET /items; nothing is hard-coded.
 */
export function ItemPicker({
  value,
  onChange,
  excludeId,
  includeDiscontinued = false,
  placeholder = "Search name, salt or code",
  testId,
  id,
  ...aria
}: Props) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const found = useItemPicker(q);
  const options = pickableMedicines(found.data?.items ?? [], excludeId, includeDiscontinued);
  const optionRefs = useRef<(HTMLButtonElement | null)[]>([]);
  // Set when a pick just happened: the "Change" button that replaces the search box takes the focus the moment it mounts.
  const focusChange = useRef(false);

  const pick = (item: { id?: string; name?: string }) => {
    if (!item.id) return;
    onChange({ id: item.id, name: item.name ?? "" });
    setText("");
    // The search box is gone once a medicine is chosen: keep the keyboard focus on this field.
    focusChange.current = true;
  };

  if (value) {
    return (
      <div
        className="flex min-h-9 items-center justify-between gap-2 rounded-ctl border border-line px-3 py-1"
        data-testid={`${testId}-chosen`}
      >
        <span className="min-w-0 truncate text-[13.5px] text-ink">
          {value.name}
        </span>
        <Button
          ref={(el) => {
            if (el && focusChange.current) {
              focusChange.current = false;
              el.focus();
            }
          }}
          id={id}
          variant="ghost"
          size="sm"
          onClick={() => onChange(null)}
          aria-describedby={aria["aria-describedby"]}
        >
          Change
        </Button>
      </div>
    );
  }

  const tooShort = text.trim().length > 0 && text.trim().length < MIN_SEARCH;
  return (
    <div className="flex flex-col gap-1.5">
      <div className="flex items-center gap-2">
        <Input
          id={id}
          type="search"
          autoComplete="off"
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder={placeholder}
          data-testid={testId}
          {...aria}
          onKeyDown={(e) => {
            if (e.key === "Enter") {
              // Enter picks; it must never submit the form behind the picker.
              e.preventDefault();
              if (options[0]) pick(options[0]);
            } else if (e.key === "ArrowDown" && options.length) {
              e.preventDefault();
              optionRefs.current[0]?.focus();
            }
          }}
        />
      </div>
      {tooShort && (
        <p className="text-[12.5px] text-ink-3">
          Type at least {MIN_SEARCH} letters to search.
        </p>
      )}
      {q && found.isError && (
        <p className="text-[12.5px] text-critical">
          {problemMessage(found.error, "Couldn't search the medicines.")}
        </p>
      )}
      {q && !found.isError && (
        <ul
          role="listbox"
          aria-label="Matching medicines"
          className="max-h-44 overflow-y-auto rounded-ctl border border-line p-1"
          data-testid={`${testId}-results`}
        >
          {found.isPending ? (
            <li className="px-2.5 py-1.5 text-[13px] text-ink-3">Searching…</li>
          ) : options.length === 0 ? (
            <li className="px-2.5 py-1.5 text-[13px] text-ink-3">
              No active medicine matches.
            </li>
          ) : (
            options.map((m, i) => (
              <li key={m.id} role="presentation">
                <button
                  ref={(el) => {
                    optionRefs.current[i] = el;
                  }}
                  type="button"
                  role="option"
                  aria-selected={false}
                  onClick={() => pick(m)}
                  onKeyDown={(e) => {
                    if (e.key === "ArrowDown") {
                      e.preventDefault();
                      optionRefs.current[i + 1]?.focus();
                    } else if (e.key === "ArrowUp") {
                      e.preventDefault();
                      if (i === 0) document.getElementById(id ?? "")?.focus();
                      else optionRefs.current[i - 1]?.focus();
                    }
                  }}
                  className="flex min-h-8 w-full items-center justify-between gap-2 rounded-tab px-2.5 py-1 text-left text-[13.5px] text-ink hover:bg-hover focus-visible:bg-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:min-h-10"
                >
                  <span className="truncate">{m.name}</span>
                  {m.manufacturerName && (
                    <span className="shrink-0 text-[12px] text-ink-3">
                      {m.manufacturerName}
                    </span>
                  )}
                </button>
              </li>
            ))
          )}
        </ul>
      )}
    </div>
  );
}
