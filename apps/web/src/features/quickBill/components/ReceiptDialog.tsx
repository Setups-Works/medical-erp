"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import type { PosBill, PosOptions } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Icon, Select, formatMoney } from "@marunthagam/ui";
import { usePrintInvoice, usePrintView } from "@/features/sales/queries";
import { PRINT_PERMISSION, printHref } from "@/features/sales/printUtils";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { escposReceipt, receiptLines, receiptText } from "@marunthagam/ui/receipt";
import { PrinterError, bluetoothSupported, connectPrinter, forgetPrinter } from "../printer";
import { publicWebOrigin } from "@/lib/publicAddress";

const PAPER_KEY = "meno.quickbill.paper";

/** The bill is saved: print it on the Bluetooth printer, or print or share it from the phone. */
export function ReceiptDialog({ bill, printer, onClose }: { bill: PosBill; printer: PosOptions["bluetoothPrinter"]; onClose: () => void }) {
  const router = useRouter();
  const canPrint = usePermissions().has(PRINT_PERMISSION);
  const view = usePrintView(bill.id ?? "", canPrint);
  const record = usePrintInvoice(bill.id ?? "");
  const copyKey = useIdempotencyKey();
  const widths = printer?.columns ?? [];
  const [columns, setColumns] = useState(() => {
    const kept = Number(localStorage.getItem(PAPER_KEY));
    return widths.includes(kept) ? kept : (widths[0] ?? 32);
  });
  const [status, setStatus] = useState<{ tone: "success" | "critical" | "info"; text: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const change = /[1-9]/.test(bill.changeDue ?? "");

  const toBluetooth = async () => {
    if (!printer || !view.data) return;
    setBusy(true);
    setStatus(null);
    try {
      // First, while the tap is fresh: the browser only then shows its list of devices.
      const device = await connectPrinter(printer);
      // The API counts the copy (a second one says "Duplicate copy"); the same key until it has printed.
      const done = await record.mutateAsync({ template: columns <= 32 ? "THERMAL_2" : "THERMAL_3", idempotencyKey: copyKey.get() });
      await device.print(escposReceipt(receiptLines(view.data, done.copy ?? null, columns, { changeDue: bill.changeDue, verifyOrigin: publicWebOrigin() ?? undefined, token: done.verifyToken })));
      copyKey.reset();
      setStatus({ tone: "success", text: `Sent to ${device.name}.` });
    } catch (e) {
      setStatus({ tone: "critical", text: e instanceof PrinterError ? e.message : problemMessage(e, "Couldn't print the bill.") });
    } finally {
      setBusy(false);
    }
  };

  const share = async () => {
    const body = view.data ? `${receiptText(receiptLines(view.data, null, columns, { changeDue: bill.changeDue }))}\nShared copy` : `Bill ${bill.docNo}: total ${formatMoney(bill.grandTotal)}`;
    try {
      if (navigator.share) await navigator.share({ title: `Bill ${bill.docNo}`, text: body });
      else {
        await navigator.clipboard.writeText(body);
        setStatus({ tone: "info", text: "Bill copied. Paste it into a message." });
      }
    } catch (e) {
      // Closing the share sheet is not an error.
      if ((e as Error).name !== "AbortError") setStatus({ tone: "critical", text: "Couldn't share the bill from this browser." });
    }
  };

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        className="sm:max-w-[400px]"
        title={<span className="flex items-center gap-2"><Icon name="check-circle" className="text-success" />Bill saved</span>}
        onOpenAutoFocus={(e) => { e.preventDefault(); (e.currentTarget as HTMLElement).querySelector<HTMLButtonElement>("[data-testid=quick-new-bill]")?.focus(); }}
        footer={<Button onClick={onClose} data-testid="quick-new-bill">New bill (Enter)</Button>}
      >
        <div className="flex flex-col gap-3" data-testid="quick-done">
          <p className="flex justify-between gap-3 text-ink"><span className="font-mono">{bill.docNo}</span><b className="font-mono tabular-nums">{formatMoney(bill.grandTotal)}</b></p>
          {change && <p className="text-[15px] font-medium text-ink">Please give change {formatMoney(bill.changeDue)}</p>}
          {!canPrint && <Callout tone="info">You don&rsquo;t have permission to print bills. Ask the business owner if you need it.</Callout>}
          {view.isError && <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void view.refetch()}>Try again</Button>}>{problemMessage(view.error, "Couldn't load the bill for printing.")}</Callout>}
          {canPrint && (
            <>
              {bluetoothSupported() ? (
                <div className="flex flex-col gap-2">
                  {widths.length > 1 && (
                    <Select
                      aria-label="Paper width"
                      value={String(columns)}
                      onValueChange={(v) => { setColumns(Number(v)); localStorage.setItem(PAPER_KEY, v); }}
                      options={widths.map((w) => ({ value: String(w), label: `${w} characters a line` }))}
                    />
                  )}
                  <Button onClick={() => void toBluetooth()} loading={busy} disabled={!view.data} data-testid="quick-bluetooth">Print on a Bluetooth printer</Button>
                  <Button variant="link" className="self-start text-[12px]" onClick={() => { forgetPrinter(); setStatus({ tone: "info", text: "The next print asks which printer to use." }); }}>Choose another printer</Button>
                </div>
              ) : (
                <Callout tone="info"><span data-testid="quick-no-bluetooth">This browser can&rsquo;t print to a Bluetooth printer. Use Chrome on Android, or print or share the bill below.</span></Callout>
              )}
              <Button variant="outline" onClick={() => router.push(printHref(bill.id ?? ""))} data-testid="quick-phone-print">Print with the phone</Button>
            </>
          )}
          <Button variant="outline" onClick={() => void share()} data-testid="quick-share">Share the bill</Button>
          <div role="status" aria-live="polite">{status && <Callout tone={status.tone} data-testid="quick-print-status">{status.text}</Callout>}</div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
