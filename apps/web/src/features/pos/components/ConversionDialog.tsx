"use client";

import { useState } from "react";
import type { PosConversion } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Dialog, DialogContent, Skeleton, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import type { CartLine } from "../cart";
import { usePosConversions } from "../queries";

/**
 * POS-23: a cheaper medicine with the same salts and strength for each line that has one in stock. The pharmacist ticks
 * each swap; nothing is chosen for them. The server decides which medicines may be offered and checks again when billing.
 */
export function ConversionDialog({ branchId, lines, onClose, onClosed, onApply }: {
  branchId: string | undefined;
  lines: CartLine[];
  onClose: () => void;
  onClosed: () => void;
  onApply: (chosen: PosConversion[]) => void;
}) {
  // The bill as it was when the dialog opened: it can't change underneath.
  const [request] = useState({ branchId, lines: lines.map((l) => ({ itemId: l.item.id!, batchId: l.batch.id!, qty: l.loose ? undefined : l.qty, looseQty: l.loose ? l.qty : undefined })) });
  const found = usePosConversions(request);
  const [chosen, setChosen] = useState<number[]>([]);
  const rows = found.data?.items ?? [];
  const kept = found.data?.prescriptionOnly ?? [];

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        className="sm:max-w-[560px]"
        title="Lower-price equivalents"
        description="Same salts, strength and form, in stock now. Tick each one the pharmacist and the customer agree to."
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
        footer={rows.length > 0 && (
          <Button disabled={chosen.length === 0} onClick={() => onApply(rows.filter((r) => chosen.includes(r.line ?? -1)))} data-testid="pos-convert-apply">
            {chosen.length > 0 ? `Switch ${chosen.length} ${chosen.length === 1 ? "medicine" : "medicines"}` : "Switch"}
          </Button>
        )}
      >
        {found.isError ? (
          <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void found.refetch()}>Try again</Button>}>{problemMessage(found.error, "Couldn't look for equivalents.")}</Callout>
        ) : found.isPending ? (
          <Skeleton className="h-24" />
        ) : (
          <div className="flex flex-col gap-3">
            {rows.length === 0 ? (
              <p className="text-[13.5px] text-ink-3" data-testid="pos-convert-none">Nothing cheaper with the same salts is in stock for this bill.</p>
            ) : (
              <>
                <ul className="max-h-[50dvh] divide-y divide-line overflow-y-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
                  {rows.map((r) => {
                    const line = r.line ?? -1;
                    return (
                      <li key={line}>
                        <label className="flex cursor-pointer items-start gap-3 px-3.5 py-2.5 text-[13.5px]" data-testid="pos-convert-row">
                          <Checkbox className="mt-0.5" checked={chosen.includes(line)} onChange={(e) => setChosen(e.target.checked ? [...chosen, line] : chosen.filter((l) => l !== line))} />
                          <span className="min-w-0 flex-1">
                            <span className="block text-ink">{r.item?.name}</span>
                            <span className="block text-[12px] text-ink-3">{[`Instead of ${r.fromName}`, r.looseQty ? `${r.looseQty} loose` : `Qty ${r.qty}`, r.item?.manufacturerName].filter(Boolean).join(" · ")}</span>
                          </span>
                          <span className="shrink-0 text-right tabular-nums">
                            <span className="block font-medium text-ink">Saves {formatMoney(r.saving)}</span>
                            {r.marginPct && <span className="block text-[12px] text-ink-3">Margin {r.marginPct}%</span>}
                          </span>
                        </label>
                      </li>
                    );
                  })}
                </ul>
                <p className="flex justify-between text-[13px] text-ink-3">
                  <span>If every line is switched</span>
                  <span className="tabular-nums text-ink" data-testid="pos-convert-total">Saves {formatMoney(found.data.totalSaving)}</span>
                </p>
              </>
            )}
            {kept.length > 0 && <p className="text-[12.5px] text-ink-3" data-testid="pos-convert-kept">Sold as prescribed: {kept.join(", ")}.</p>}
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
