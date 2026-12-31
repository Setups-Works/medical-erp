"use client";

import { useRef, useState } from "react";
import type { MedicineReferenceProduct } from "@marunthagam/api-client";
import { Callout, Input } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { ApiError } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";
import { REFERENCE_MIN, useMedicineReferenceProduct, useMedicineReferenceSearch } from "../addQueries";
import { mrpHint } from "../addUtils";

/** The search waits for a 200 ms pause (CAT-24); the previous request is cancelled when the text changes. */
const PAUSE_MS = 200;

type Props = {
  /** The medicine name the user is typing (the form's own field). */
  value: string;
  onChange: (value: string) => void;
  onBlur?: () => void;
  /** A reference product was picked: the form fills itself from it (every filled field stays editable). */
  onPick: (product: MedicineReferenceProduct) => void;
  /** The name is already saved (Edit medicine): don't search for it until it is changed. */
  saved?: boolean;
  /** Wired in by <Field>. */
  id?: string;
  "aria-invalid"?: boolean;
  "aria-describedby"?: string;
  "aria-required"?: boolean;
};

/**
 * The Medicine name field of Add and Edit medicine, with search-as-you-type (CAT-24): what is typed is the name, and matches
 * from the Indian medicine reference are listed under it. Picking one fills the rest of the form. Keyboard: type,
 * ↓ / ↑ walk the matches, Enter or Space picks the focused one, Esc closes the list (Enter in the box still just
 * saves or does nothing special). If the reference is down the form simply keeps working by hand. The list is inline (not a
 * popup) so the dialog or tab can't clip it. Calls only marunthagam-api, never the provider.
 */
export function MedicineReferenceSearch({ value, onChange, onBlur, onPick, saved = false, ...aria }: Props) {
  // After a pick the name equals the picked product: don't search for it again, and Esc hides the list until the next edit.
  const [settled, setSettled] = useState<string | null>(saved ? value : null);
  const text = settled === value ? "" : value;
  const q = useDebouncedValue(text.trim().replace(/\s+/g, " "), PAUSE_MS);
  const search = useMedicineReferenceSearch(q);
  const product = useMedicineReferenceProduct();
  const refs = useRef<(HTMLButtonElement | null)[]>([]);
  const input = useRef<HTMLInputElement>(null);
  const hits = search.data?.hits ?? [];
  const typedEnough = text.trim().length >= REFERENCE_MIN;
  const waiting = typedEnough && (q !== text.trim().replace(/\s+/g, " ") || search.isFetching);
  const unavailable = search.error instanceof ApiError && (search.error.status === 503 || search.error.status === 429);

  const pick = async (productId?: string) => {
    if (!productId) return;
    try {
      const p = await product.mutateAsync(productId);
      setSettled(p.name?.trim() ?? null);
      onPick(p);
    } catch {
      // The error shows under the box (product.error); nothing is filled.
    }
  };

  return (
    <div className="flex flex-col gap-1.5" data-testid="reference-search">
      <Input
        ref={input}
        autoComplete="off"
        autoFocus
        value={value}
        onChange={(e) => {
          setSettled(null);
          onChange(e.target.value);
        }}
        onBlur={onBlur}
        data-testid="add-name"
        role="combobox"
        aria-label="Medicine name"
        aria-expanded={typedEnough && !unavailable}
        aria-controls="reference-results"
        aria-autocomplete="list"
        {...aria}
        onKeyDown={(e) => {
          if (e.key === "ArrowDown" && hits.length) {
            e.preventDefault();
            refs.current[0]?.focus();
          } else if (e.key === "Escape" && typedEnough && !unavailable) {
            // Closes the list only; a second Esc leaves the page.
            e.preventDefault();
            setSettled(value);
          }
        }}
      />
      {unavailable ? (
        <Callout tone="info" data-testid="reference-unavailable">
          {problemMessage(search.error, "The medicine reference isn't available now. Enter the details by hand.")}
        </Callout>
      ) : search.isError && typedEnough ? (
        <p className="text-[12.5px] text-ink-3">Couldn&rsquo;t search the reference. You can still enter the details by hand.</p>
      ) : null}
      {search.data?.notes && typedEnough && !search.isFetching && (
        <p className="text-[12.5px] text-ink-3" data-testid="reference-notes">
          {search.data.notes.fuzzy && <>Spelling corrected{search.data.notes.searchedAs ? <> to <span className="text-ink">{search.data.notes.searchedAs}</span></> : null}. </>}
          {search.data.notes.unitIgnored && <>The unit you typed was ignored. </>}
          {(search.data.notes.ignored?.length ?? 0) > 0 && <>Ignored: {search.data.notes.ignored?.join(", ")}.</>}
        </p>
      )}
      {product.isError && <p className="text-[12.5px] text-critical">{problemMessage(product.error, "Couldn't load that medicine.")}</p>}
      {typedEnough && !unavailable && !search.isError && (
        <ul id="reference-results" role="listbox" aria-label="Matching medicines from the reference" aria-busy={waiting} className="max-h-64 overflow-y-auto rounded-ctl border border-line p-1" data-testid="reference-results">
          {waiting && hits.length === 0 ? (
            <li className="px-2.5 py-1.5 text-[13px] text-ink-3">Searching…</li>
          ) : hits.length === 0 ? (
            <li className="px-2.5 py-1.5 text-[13px] text-ink-3">No match in the reference. Keep typing the name and fill the rest by hand.</li>
          ) : (
            hits.map((h, i) => (
              <li key={h.productId} role="presentation">
                <button
                  ref={(el) => {
                    refs.current[i] = el;
                  }}
                  type="button"
                  role="option"
                  aria-selected={false}
                  disabled={product.isPending}
                  onClick={() => void pick(h.productId)}
                  onKeyDown={(e) => {
                    if (e.key === "ArrowDown") {
                      e.preventDefault();
                      refs.current[i + 1]?.focus();
                    } else if (e.key === "ArrowUp") {
                      e.preventDefault();
                      if (i === 0) input.current?.focus();
                      else refs.current[i - 1]?.focus();
                    } else if (e.key === "Escape") {
                      e.preventDefault();
                      input.current?.focus();
                      setSettled(value);
                    }
                  }}
                  className="flex min-h-12 w-full items-start justify-between gap-3 rounded-tab px-2.5 py-1.5 text-left hover:bg-hover focus-visible:bg-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60 pointer-coarse:min-h-12"
                >
                  <span className="min-w-0">
                    <span className="block truncate text-[13.5px] text-ink">{h.name}</span>
                    <span className="block truncate text-[12px] text-ink-3">{[h.composition, h.packaging, h.manufacturer].filter(Boolean).join(" · ")}</span>
                  </span>
                  {mrpHint(h.mrp) && <span className="shrink-0 font-mono text-[12px] text-ink-3" title="Reference MRP, a hint only">{mrpHint(h.mrp)}</span>}
                </button>
              </li>
            ))
          )}
        </ul>
      )}
    </div>
  );
}
