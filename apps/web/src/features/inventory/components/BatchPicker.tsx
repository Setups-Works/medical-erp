"use client";

import { useRef, useState, type RefObject } from "react";
import type { PickableBatch } from "@marunthagam/api-client";
import { Badge, Input, formatDate } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { usePickBatches } from "../queries";
import { expiryBadge, formatQty, isSearchTooShort } from "../utils";

type Props = {
  /** Once the adjustment has a line, only that branch's batches can be added. */
  branchId?: string;
  /** Batches already on the adjustment (one line per batch). */
  taken: ReadonlySet<string>;
  onPick: (batch: PickableBatch) => void;
  inputRef: RefObject<HTMLInputElement | null>;
  /** Offer only expired batches that still have stock, listed at once (no search needed). */
  expiredOnly?: boolean;
  /** Said when `expiredOnly` finds nothing and nothing is typed. */
  emptyText?: string;
};

/**
 * Search the batches to adjust (medicine name, code or batch number, 2+ letters). The matches are listed inline under the
 * box, each with its expiry and what is on hand. Keyboard: type, Enter picks the first free match, ↓ / ↑ walk the matches,
 * Enter picks one. A batch already on the list is shown but can't be added twice.
 */
export function BatchPicker({ branchId, taken, onPick, inputRef, expiredOnly = false, emptyText }: Props) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const found = usePickBatches(q, branchId, 0, Boolean(q) || expiredOnly, expiredOnly);
  const refs = useRef<(HTMLButtonElement | null)[]>([]);
  // The list belongs to the text only once the debounce has settled and the answer is in: until then Enter must not pick from an older search.
  const settled = searchTerm(text) === q && !found.isFetching && !found.isPending;
  const options = settled ? (found.data?.items ?? []) : [];
  const free = options.filter((b) => b.batchId && !taken.has(b.batchId));

  const pick = (b: PickableBatch) => {
    onPick(b);
    setText("");
  };

  return (
    <div className="flex flex-col gap-1.5">
      <Input
        ref={inputRef}
        type="search"
        autoComplete="off"
        value={text}
        onChange={(e) => setText(e.target.value)}
        placeholder="Search medicine, code or batch to add"
        aria-label="Add a batch"
        data-testid="batch-search"
        onKeyDown={(e) => {
          if (e.key === "Enter") {
            e.preventDefault(); // never submits the form behind the picker
            if (settled && q && free[0]) pick(free[0]);
          } else if (e.key === "ArrowDown" && options.length) {
            e.preventDefault();
            refs.current[0]?.focus();
          } else if (e.key === "Escape" && text) {
            e.stopPropagation();
            setText("");
          }
        }}
      />
      {isSearchTooShort(text) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      {(q || expiredOnly) && found.isError && <p className="text-[12.5px] text-critical">{problemMessage(found.error, "Couldn't search the batches.")}</p>}
      {(q || expiredOnly) && !found.isError && (
        <ul role="listbox" aria-label="Matching batches" className="max-h-56 overflow-y-auto rounded-ctl border border-line p-1" data-testid="batch-results">
          {!settled ? (
            <li className="px-2.5 py-1.5 text-[13px] text-ink-3">Searching…</li>
          ) : options.length === 0 ? (
            <li className="px-2.5 py-1.5 text-[13px] text-ink-3" data-testid="batch-empty">
              {!expiredOnly ? "No batch matches." : q ? "No expired batch matches." : (emptyText ?? "No expired stock.")}
            </li>
          ) : (
            options.map((b, i) => {
              const already = Boolean(b.batchId && taken.has(b.batchId));
              const expiry = expiryBadge(b.expiryState);
              return (
                <li key={b.batchId} role="presentation">
                  <button
                    ref={(el) => {
                      refs.current[i] = el;
                    }}
                    type="button"
                    role="option"
                    aria-selected={false}
                    disabled={already}
                    onClick={() => pick(b)}
                    onKeyDown={(e) => {
                      if (e.key === "ArrowDown") {
                        e.preventDefault();
                        refs.current[i + 1]?.focus();
                      } else if (e.key === "ArrowUp") {
                        e.preventDefault();
                        if (i === 0) inputRef.current?.focus();
                        else refs.current[i - 1]?.focus();
                      }
                    }}
                    className="flex min-h-9 w-full flex-col gap-0.5 rounded-tab px-2.5 py-1.5 text-left text-[13.5px] text-ink hover:bg-hover focus-visible:bg-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50 pointer-coarse:min-h-10"
                    data-testid="batch-option"
                  >
                    <span className="flex items-center justify-between gap-2">
                      <span className="truncate">{b.itemName}</span>
                      <span className="shrink-0 text-[12.5px] tabular-nums text-ink-2">{formatQty(b.qty) || "0"} on hand</span>
                    </span>
                    <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
                      <span>
                        Batch <span className="font-mono">{b.batchNo}</span>
                      </span>
                      <span>{b.expiryDate ? `Expires ${formatDate(b.expiryDate)}` : "No expiry"}</span>
                      {b.branchName && <span>{b.branchName}</span>}
                      {expiry && <Badge tint={expiry.tint}>{expiry.label}</Badge>}
                      {b.status && b.status !== "ACTIVE" && <Badge tint="red">{b.status.charAt(0) + b.status.slice(1).toLowerCase()}</Badge>}
                      {already && <span>Already on the list</span>}
                    </span>
                  </button>
                </li>
              );
            })
          )}
        </ul>
      )}
      {expiredOnly && settled && (found.data?.totalItems ?? 0) > options.length && (
        <p className="text-[12.5px] text-ink-3" data-testid="batch-more">
          Showing {options.length} of {found.data?.totalItems}. Type a medicine or batch to narrow the list.
        </p>
      )}
    </div>
  );
}
