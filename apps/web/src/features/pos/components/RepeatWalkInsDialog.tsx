"use client";

import type { PosRepeatWalkIn } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useRepeatWalkIns } from "../queries";

/** POS-30: walk-ins who came more than once with the same mobile, to be saved as customers. */
export function RepeatWalkInsDialog({ onSave, onClose, onClosed }: { onSave: (walkIn: PosRepeatWalkIn) => void; onClose: () => void; onClosed: () => void }) {
  const list = useRepeatWalkIns();
  const rows = list.data?.items ?? [];
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent title="Walk-ins who came again" description="Same mobile on more than one bill. Ask before saving someone as a customer." onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}>
        {list.isError ? (
          <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void list.refetch()}>Try again</Button>}>{problemMessage(list.error, "Couldn't load the list.")}</Callout>
        ) : list.isPending ? (
          <Skeleton className="h-24" />
        ) : rows.length === 0 ? (
          <p className="text-[13.5px] text-ink-3" data-testid="pos-no-repeats">No walk-in has come back yet.</p>
        ) : (
          <ul className="max-h-[50dvh] divide-y divide-line overflow-y-auto rounded-tile text-[13.5px] shadow-[inset_0_0_0_1px_var(--line)]">
            {rows.map((r) => (
              <li key={r.mobile} className="flex items-center justify-between gap-3 px-3.5 py-2.5" data-testid="pos-repeat-walk-in">
                <span className="min-w-0"><span className="block truncate text-ink">{r.name || "No name given"} · <span className="tabular-nums">{r.mobile}</span></span><span className="block text-[12px] text-ink-3">{r.visits} bills · {formatMoney(r.total)} · last {formatDate(r.lastVisit ?? "")}</span></span>
                <Button size="sm" variant="outline" onClick={() => onSave(r)}>Save as customer</Button>
              </li>
            ))}
          </ul>
        )}
      </DialogContent>
    </Dialog>
  );
}
