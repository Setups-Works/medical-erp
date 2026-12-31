"use client";

import { useRef, useState } from "react";
import type { HeldBillDetail, PosItem } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Skeleton } from "@marunthagam/ui";
import { useDiscardHeldBill } from "@/features/sales/heldQueries";
import { customerName, relativeTime } from "@/features/sales/heldUtils";
import { problemMessage } from "@/lib/problem";
import type { LocalHeld } from "@/features/offline/types";
import { LocalHeldList } from "./LocalHeldList";
import { heldToCart, type CartLine } from "../cart";
import { useBranchHeldBills, useOpenHeldBill } from "../queries";

type Found = { bill: HeldBillDetail; lines: CartLine[]; missing: string[] };

/**
 * Recall a held bill (F7, POS-09): its medicines are looked up at today's stock and price first, then it is taken off the
 * held list (which frees the stock it was keeping, and stops a second counter recalling it), and only then it fills the bill.
 */
export function RecallDialog({ branchId, looseSale, cutOff, here, onRecallHere, onClose, onClosed, onRecalled }: {
  branchId: string | undefined;
  looseSale: boolean;
  /** No connection: only what is held on this computer. */
  cutOff: boolean;
  here: readonly LocalHeld[];
  onRecallHere: (held: LocalHeld) => void;
  onClose: () => void;
  onClosed: () => void;
  onRecalled: (bill: HeldBillDetail, lines: CartLine[]) => void;
}) {
  const held = useBranchHeldBills(branchId, !cutOff);
  const open = useOpenHeldBill();
  const take = useDiscardHeldBill();
  const [short, setShort] = useState<Found | null>(null);
  const list = useRef<HTMLUListElement>(null);
  const busy = open.isPending || take.isPending;
  const failure = open.error ?? take.error;
  const rows = held.data?.items ?? [];

  const finish = async ({ bill, lines }: Found) => {
    try {
      await take.mutateAsync({ id: bill.id ?? "", version: bill.version ?? 0 });
    } catch {
      setShort(null);
      return; // shown from take.error; the list reloads itself
    }
    onRecalled(bill, lines);
  };
  const recall = async (id: string) => {
    if (busy) return;
    setShort(null);
    take.reset();
    let answer: { bill: HeldBillDetail; items: Map<string, PosItem> };
    try {
      answer = await open.mutateAsync({ id, branchId });
    } catch {
      return; // shown from open.error
    }
    const pairs = (answer.bill.lines ?? []).map((held) => ({ held, line: heldToCart(held, answer.items.get(held.itemId ?? ""), looseSale) }));
    const found = { bill: answer.bill, lines: pairs.flatMap((p) => (p.line ? [p.line] : [])), missing: pairs.filter((p) => !p.line).map((p) => p.held.itemName ?? "") };
    if (found.missing.length > 0) setShort(found);
    else await finish(found);
  };

  return (
    <Dialog open onOpenChange={(o) => !o && !busy && onClose()}>
      <DialogContent
        title="Recall a held bill"
        description="Prices, tax and stock are worked out again now."
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
      >
        {failure && <Callout tone="critical"><span data-testid="pos-recall-error">{problemMessage(failure, "Couldn't recall this bill. Try again.")}</span></Callout>}
        {short && (
          <Callout
            tone="warning"
            action={short.lines.length > 0 ? <Button size="sm" variant="outline" loading={take.isPending} onClick={() => void finish(short)} data-testid="pos-recall-rest">Recall the rest</Button> : undefined}
          >
            <span data-testid="pos-recall-missing">Not in stock here now: {short.missing.join(", ")}. The bill is still on hold.</span>
          </Callout>
        )}
        {here.length > 0 && <LocalHeldList held={here} onRecall={onRecallHere} />}
        {cutOff ? (
          <p className="text-[13px] text-ink-3">{here.length === 0 ? "No bill is held on this computer. " : ""}Bills held while online need the connection.</p>
        ) : held.isError ? (
          <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void held.refetch()}>Try again</Button>}>{problemMessage(held.error, "Couldn't load the held bills.")}</Callout>
        ) : held.isPending ? (
          <Skeleton className="h-24" />
        ) : rows.length === 0 ? here.length > 0 ? null : (
          <p className="text-[13.5px] text-ink-3">No held bills at this branch.</p>
        ) : (
          <ul
            ref={list}
            aria-label="Held bills"
            className="flex max-h-[50dvh] flex-col divide-y divide-line overflow-y-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]"
            onKeyDown={(e) => {
              if (e.key !== "ArrowDown" && e.key !== "ArrowUp") return;
              e.preventDefault();
              const all = Array.from(list.current?.querySelectorAll("button") ?? []);
              const at = all.indexOf(document.activeElement as HTMLButtonElement);
              all[Math.min(all.length - 1, Math.max(0, at + (e.key === "ArrowDown" ? 1 : -1)))]?.focus();
            }}
          >
            {rows.map((b, i) => (
              <li key={b.id}>
                <Button variant="ghost" autoFocus={i === 0 && here.length === 0} aria-disabled={busy} onClick={() => void recall(b.id ?? "")} className="flex h-auto w-full items-start justify-between gap-3 rounded-none px-3.5 py-2.5 text-left font-normal whitespace-normal pointer-coarse:h-auto focus-visible:bg-accent-wash focus-visible:outline-none aria-disabled:opacity-60" data-testid="pos-recall-bill">
                  <span className="min-w-0">
                    <span className="block truncate text-[13.5px] font-medium text-ink">{b.label || customerName(b.customerName)}</span>
                    <span className="block truncate text-[12px] text-ink-3">{[b.label ? customerName(b.customerName) : "", b.heldByName, relativeTime(b.heldAt)].filter(Boolean).join(" · ")}</span>
                  </span>
                  <span className="shrink-0 text-[12.5px] text-ink-3">{b.lineCount} {b.lineCount === 1 ? "line" : "lines"}</span>
                </Button>
              </li>
            ))}
          </ul>
        )}
      </DialogContent>
    </Dialog>
  );
}
