"use client";

import type { PosItem } from "@marunthagam/api-client";
import { Badge, Dialog, DialogContent, formatDate, formatMoney } from "@marunthagam/ui";
import { DrugReference } from "@/features/catalog/components/DrugReference";
import { totalStock } from "../cart";
import { scheduleTint } from "../schedule";

/** F1: the medicine's stock by batch and the drug reference (CAT-21), without leaving the bill. */
export function ItemInfoDialog({ item, onClose, onClosed }: { item: PosItem; onClose: () => void; onClosed: () => void }) {
  const batches = item.batches ?? [];
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="sm:max-w-[620px]" title={item.name ?? ""} description={[item.rack && `Rack ${item.rack}`, item.composition, item.packLabel, item.manufacturerName].filter(Boolean).join(" · ") || "No composition recorded"} onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}>
        <div className="flex max-h-[65dvh] flex-col gap-4 overflow-y-auto" data-testid="pos-item-info">
          <p className="flex flex-wrap items-center gap-2 text-[13px] text-ink-3">
            {item.schedule && <Badge tint={scheduleTint(item.schedule)}>{item.schedule}</Badge>}
            {item.hsnCode && <span className="font-mono">HSN {item.hsnCode}</span>}
            <span>{item.gstRate ? `GST ${item.gstRate}%` : "No GST rate"}</span>
            <span>{batches.length > 0 ? `${totalStock(item)} in stock` : item.blockedReason ? "Not for sale" : "No stock"}</span>
          </p>
          {item.blockedReason && <p role="alert" className="text-[13px] text-critical">{item.blockedReason}</p>}
          {batches.length > 0 && (
            <ul aria-label="Batches" className="divide-y divide-line rounded-tile text-[13px] shadow-[inset_0_0_0_1px_var(--line)]">
              {batches.map((b) => (
                <li key={b.id} className="flex flex-wrap justify-between gap-x-3 px-3.5 py-2">
                  <span className="font-mono text-ink">{b.batchNo}</span>
                  <span className="text-ink-3">{b.expiryDate ? `Expires ${formatDate(b.expiryDate)}` : "No expiry"}</span>
                  <span className="tabular-nums text-ink-2">{b.onHandQty} left · {formatMoney(b.mrp)}</span>
                </li>
              ))}
            </ul>
          )}
          <DrugReference itemId={item.id ?? ""} />
        </div>
      </DialogContent>
    </Dialog>
  );
}
