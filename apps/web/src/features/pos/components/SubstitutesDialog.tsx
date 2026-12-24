"use client";

import type { PosItem } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Skeleton, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { totalStock, type PosBatchRef } from "../cart";
import { usePosSubstitutes } from "../queries";

/**
 * POS-16: what else has the same salts and strength, for a medicine with no stock or for a line on the bill. The server puts
 * them in the order the business prefers: early expiry and margin, by its own weights (POS-24).
 */
export function SubstitutesDialog({ branchId, item, onClose, onClosed, onPick }: {
  branchId: string | undefined;
  item: PosItem;
  onClose: () => void;
  onClosed: () => void;
  onPick: (choice: { item: PosItem; batch: PosBatchRef }) => void;
}) {
  const found = usePosSubstitutes(branchId, item.id ?? "");
  const rows = found.data?.items ?? [];
  const first = rows.findIndex((r) => (r.batches ?? []).length > 0);
  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent
        title={`Substitutes for ${item.name}`}
        description="Same salts, strength and form. A pharmacist confirms any substitution with the customer."
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
      >
        {found.isError ? (
          <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void found.refetch()}>Try again</Button>}>{problemMessage(found.error, "Couldn't load substitutes.")}</Callout>
        ) : found.isPending ? (
          <Skeleton className="h-24" />
        ) : rows.length === 0 ? (
          <p className="text-[13.5px] text-ink-3" data-testid="pos-no-substitutes">No substitute in your medicine list.</p>
        ) : (
          <ul aria-label="Substitutes" className="flex max-h-[50dvh] flex-col divide-y divide-line overflow-y-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
            {rows.map((r, i) => {
              const batch = r.batches?.[0];
              return (
                <li key={r.id}>
                  <Button
                    variant="ghost"
                    autoFocus={i === first}
                    disabled={!batch}
                    onClick={() => batch && onPick({ item: r, batch })}
                    className="flex h-auto w-full items-start justify-between gap-3 rounded-none px-3.5 py-2.5 text-left"
                    data-testid="pos-substitute"
                  >
                    <span className="min-w-0">
                      <span className="block truncate text-[13.5px] font-medium text-ink">{r.name}</span>
                      <span className="block truncate text-[12px] text-ink-3">{[r.packLabel, r.manufacturerName].filter(Boolean).join(" · ")}</span>
                    </span>
                    <span className="shrink-0 text-right text-[12.5px] tabular-nums text-ink-3">
                      <span className="block">{batch ? `${totalStock(r)} in stock · ${formatMoney(batch.mrp)}` : "No stock"}</span>
                      {batch && <span className="block text-[12px]">{[batch.expiryDate && `Exp ${batch.expiryDate.slice(5, 7)}/${batch.expiryDate.slice(2, 4)}`, r.marginPct && `Margin ${r.marginPct}%`].filter(Boolean).join(" · ")}</span>}
                    </span>
                  </Button>
                </li>
              );
            })}
          </ul>
        )}
      </DialogContent>
    </Dialog>
  );
}
