"use client";

import { Button } from "@marunthagam/ui";
import type { LocalHeld } from "@/features/offline/types";
import { customerName, relativeTime } from "@/features/sales/heldUtils";

/** The bills held on this computer without a connection. */
export function LocalHeldList({ held, onRecall }: { held: readonly LocalHeld[]; onRecall: (held: LocalHeld) => void }) {
  return (
    <ul aria-label="Held on this computer" className="flex max-h-[50dvh] flex-col divide-y divide-line overflow-y-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
      {held.map((h, i) => {
        const count = h.request.lines?.length ?? 0;
        return (
          <li key={h.key}>
            <Button variant="ghost" autoFocus={i === 0} onClick={() => onRecall(h)} className="flex h-auto w-full items-start justify-between gap-3 rounded-none px-3.5 py-2.5 text-left font-normal whitespace-normal pointer-coarse:h-auto focus-visible:bg-accent-wash focus-visible:outline-none" data-testid="pos-recall-local">
              <span className="min-w-0">
                <span className="block truncate text-[13.5px] font-medium text-ink">{customerName(h.customer.name)}</span>
                <span className="block truncate text-[12px] text-ink-3">On this computer · {relativeTime(h.heldAt)}</span>
              </span>
              <span className="shrink-0 text-[12.5px] text-ink-3">{count} {count === 1 ? "line" : "lines"}</span>
            </Button>
          </li>
        );
      })}
    </ul>
  );
}
