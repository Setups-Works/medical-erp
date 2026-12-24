/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
"use client";

import { useEffect } from "react";
import { Button, Callout, Sheet, Skeleton, formatMoney } from "@marunthagam/ui";
import { chequeDateText } from "@marunthagam/validation";
import { amountInWords } from "@/features/sales/printUtils";
import { problemMessage } from "@/lib/problem";
import { useChequePrint } from "../queries";

const mm = (v: string | undefined) => `${v ?? 0}mm`;

/**
 * Prints a cheque on the bank's leaf (ACC-16): the date, payee, amount in words and figures, and the "A/c payee" crossing are placed at the millimetre positions of the
 * leaf's format, on a page of the leaf's size. Put the leaf in the printer and use the browser's print (no margins, 100% scale); a test print on plain paper first is wise.
 * The amount in figures is formatted from the server's decimal text. Needs payment.cheque.view.
 */
export function ChequePrintSheet({ id, onClose }: { id: string | null; onClose: () => void }) {
  const q = useChequePrint(id);
  const p = q.data;
  const f = p?.format;
  // The leaf is the only thing on the printed page.
  useEffect(() => {
    if (!p) return;
    const style = document.createElement("style");
    style.dataset.chequePrint = "1";
    style.textContent = `@media print { body * { visibility: hidden !important; } #cheque-leaf, #cheque-leaf * { visibility: visible !important; } #cheque-leaf { position: fixed; left: 0; top: 0; background: none !important; } #cheque-leaf, #cheque-leaf * { color: black !important; } @page { size: ${f?.widthMm}mm ${f?.heightMm}mm; margin: 0; } }`;
    document.head.appendChild(style);
    return () => style.remove();
  }, [p, f?.widthMm, f?.heightMm]);
  const at = (x: string | undefined, y: string | undefined): React.CSSProperties => ({ position: "absolute", left: mm(x), top: mm(y), whiteSpace: "nowrap", fontSize: "11pt", lineHeight: 1.1 });
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={p?.leaf?.number ? `Print cheque ${p.leaf.number}` : "Print cheque"} description={p?.leaf?.payee}>
      {q.isError ? (
        <Callout tone="critical">{problemMessage(q.error, "Couldn't open this cheque.")}</Callout>
      ) : !p || !f ? (
        <Skeleton className="h-40" />
      ) : (
        <div className="flex flex-col gap-3" data-testid="cheque-print">
          <p className="text-[13px] text-ink-2">{`${p.leaf?.bankName} ending ${p.leaf?.accountLast4} · ${f.name} (${f.widthMm} x ${f.heightMm} mm) · ${formatMoney(p.leaf?.amount)}`}</p>
          <div className="overflow-auto rounded-card border border-hairline bg-paper p-2">
            <div id="cheque-leaf" style={{ position: "relative", width: mm(f.widthMm), height: mm(f.heightMm), }} className="font-sans text-ink" data-testid="cheque-leaf">
              <span style={at(f.crossingX, f.crossingY)}>A/c Payee</span>
              <span style={at(f.dateX, f.dateY)}>{chequeDateText(p.leaf?.chequeDate ?? "", f.dateFormat ?? "DDMMYYYY")}</span>
              <span style={at(f.payeeX, f.payeeY)}>{p.leaf?.payee}</span>
              <span style={at(f.wordsX, f.wordsY)}>{amountInWords(p.leaf?.amount)}</span>
              <span style={at(f.amountX, f.amountY)}>{`**${p.leaf?.amount}`}</span>
            </div>
          </div>
          <div className="flex justify-end"><Button onClick={() => window.print()} data-testid="cheque-print-go">Print</Button></div>
        </div>
      )}
    </Sheet>
  );
}
