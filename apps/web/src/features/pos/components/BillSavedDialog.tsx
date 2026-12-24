"use client";

import { useRouter } from "next/navigation";
import type { PosBill } from "@marunthagam/api-client";
import { Button, Dialog, DialogContent, Icon, Kbd, formatDate, formatMoney } from "@marunthagam/ui";
import { printHref } from "@/features/sales/printUtils";
import { salesInvoiceHref } from "@/features/sales/utils";

export type SavedBill = { bill: PosBill; customer: string; lineCount: number };

/** The bill is posted: Enter starts the next one, P opens the print page. */
export function BillSavedDialog({ saved, whatsapp, canPrint, onClose, onClosed }: { saved: SavedBill; whatsapp?: string; canPrint: boolean; onClose: () => void; onClosed: () => void }) {
  const router = useRouter();
  const { bill, customer, lineCount } = saved;
  const print = () => router.push(printHref(bill.id ?? ""));
  const change = /[1-9]/.test(bill.changeDue ?? "");
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        className="sm:max-w-[380px]"
        title={<span className="flex items-center gap-2"><Icon name="check-circle" className="text-success" />Bill saved</span>}
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
        onOpenAutoFocus={(e) => { e.preventDefault(); (e.currentTarget as HTMLElement).querySelector<HTMLButtonElement>("[data-testid=pos-new-bill]")?.focus(); }}
        onKeyDown={(e) => {
          if (e.key.toLowerCase() !== "p" || e.ctrlKey || e.metaKey || e.altKey || !canPrint) return;
          e.preventDefault();
          print();
        }}
        footer={
          <>
            {canPrint && <Button variant="outline" onClick={print} data-testid="pos-print">Print invoice <Kbd>P</Kbd></Button>}
            <Button onClick={onClose} data-testid="pos-new-bill">New bill (Enter)</Button>
          </>
        }
      >
        <div className="flex flex-col gap-1.5 border-y border-dashed border-line-2 py-3 text-[13px] text-ink-2" data-testid="pos-done">
          <Row left={<a className="font-mono font-medium text-ink underline underline-offset-2" href={salesInvoiceHref(bill.id ?? "")}>{bill.docNo}</a>} right={bill.docDate ? formatDate(bill.docDate) : ""} />
          <Row left={customer} right={bill.paymentLabel} />
          <Row left={`${lineCount} ${lineCount === 1 ? "line" : "lines"}`} right="" />
          <Row left={<b className="font-semibold text-ink">Total</b>} right={<b className="font-mono font-semibold tabular-nums text-ink">{formatMoney(bill.grandTotal)}</b>} />
          {change && <p className="mt-1 text-[15px] font-medium text-ink">Please give change {formatMoney(bill.changeDue)}</p>}
          {whatsapp && <p className="mt-1 text-[12.5px] text-ink-3" role="status" data-testid="pos-whatsapp">{whatsapp}</p>}
        </div>
      </DialogContent>
    </Dialog>
  );
}

function Row({ left, right }: { left: React.ReactNode; right: React.ReactNode }) {
  return <p className="flex justify-between gap-3"><span className="min-w-0 truncate">{left}</span><span className="shrink-0">{right}</span></p>;
}
