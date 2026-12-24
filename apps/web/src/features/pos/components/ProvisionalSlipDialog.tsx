"use client";

import { createPortal } from "react-dom";
import type { PosQuote } from "@marunthagam/api-client";
import { Button, Dialog, DialogContent, Icon, Kbd, formatDate, formatMoney } from "@marunthagam/ui";
import { printBill } from "@/features/sales/desktopPrint";

export type ProvisionalSlip = {
  shop: string;
  /** The bill's own id on this computer: what to quote until the server numbers it. */
  reference: string;
  at: string;
  customer: string;
  quote: PosQuote;
  change: string;
};

/**
 * A bill kept on this computer (POS-15). It has no invoice number yet, and both the screen and the printed slip say so:
 * the number is given when the server accepts it.
 */
export function ProvisionalSlipDialog({ slip, onClose, onClosed }: { slip: ProvisionalSlip; onClose: () => void; onClosed: () => void }) {
  const change = /[1-9]/.test(slip.change);
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        className="sm:max-w-[400px]"
        title={<span className="flex items-center gap-2"><Icon name="alert" className="text-warning" />Saved on this computer</span>}
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
        onOpenAutoFocus={(e) => { e.preventDefault(); (e.currentTarget as HTMLElement).querySelector<HTMLButtonElement>("[data-testid=pos-new-bill]")?.focus(); }}
        onKeyDown={(e) => {
          if (e.key.toLowerCase() !== "p" || e.ctrlKey || e.metaKey || e.altKey) return;
          e.preventDefault();
          void printBill();
        }}
        footer={
          <>
            <Button variant="outline" onClick={() => void printBill()} data-testid="pos-slip-print">Print slip <Kbd>P</Kbd></Button>
            <Button onClick={onClose} data-testid="pos-new-bill">New bill (Enter)</Button>
          </>
        }
      >
        <p className="text-[13px] text-ink-2">It will be sent and numbered when the connection returns.</p>
        <div className="max-h-[45dvh] overflow-y-auto" data-testid="pos-slip">
          <Slip slip={slip} />
        </div>
        {change && <p className="text-[15px] font-medium text-ink">Please give change {formatMoney(slip.change)}</p>}
        <PrintCopy slip={slip} />
      </DialogContent>
    </Dialog>
  );
}

/** A copy outside the app that is all the printer sees. */
function PrintCopy({ slip }: { slip: ProvisionalSlip }) {
  return createPortal(
    <div data-provisional-slip className="hidden print:block">
      <style>{"@media print { body > :not([data-provisional-slip]) { display: none !important; } }"}</style>
      <Slip slip={slip} />
    </div>,
    document.body,
  );
}

function Slip({ slip }: { slip: ProvisionalSlip }) {
  const t = slip.quote.totals;
  return (
    <div className="flex flex-col gap-1 border-y border-dashed border-line-2 py-3 text-[12.5px] text-ink">
      <p className="text-center font-medium">{slip.shop}</p>
      <p className="text-center font-semibold uppercase">Provisional slip: not yet numbered</p>
      <p className="text-center text-ink-2">Not a tax invoice. Ref {slip.reference.slice(0, 8).toUpperCase()}</p>
      <p className="flex justify-between gap-3"><span className="min-w-0 truncate">{slip.customer}</span><span className="shrink-0">{slip.at}</span></p>
      <ul className="border-t border-dashed border-line-2 pt-1">
        {(slip.quote.lines ?? []).map((l, i) => (
          <li key={i} className="flex justify-between gap-3">
            <span className="min-w-0">
              <span className="block">{l.itemName} × {l.looseQty ? `${l.looseQty} loose` : l.qty}</span>
              <span className="block text-[11.5px] text-ink-3">Batch {l.batchNo}, expiry {l.expiryDate ? formatDate(l.expiryDate) : ""}, MRP {formatMoney(l.mrp)}</span>
            </span>
            <span className="shrink-0 tabular-nums">{formatMoney(l.total)}</span>
          </li>
        ))}
      </ul>
      <Sum label="Taxable" value={t?.taxable} />
      <Sum label="CGST" value={t?.cgst} />
      <Sum label="SGST" value={t?.sgst} />
      {/[1-9]/.test(t?.cess ?? "") && <Sum label="Cess" value={t?.cess} />}
      <Sum label="Round off" value={t?.roundOff} />
      <p className="flex justify-between border-t border-dashed border-line-2 pt-1 text-[14px] font-semibold"><span>Total</span><span className="tabular-nums">{formatMoney(t?.grandTotal)}</span></p>
    </div>
  );
}

function Sum({ label, value }: { label: string; value: string | undefined }) {
  return <p className="flex justify-between text-ink-2"><span>{label}</span><span className="tabular-nums">{formatMoney(value)}</span></p>;
}
