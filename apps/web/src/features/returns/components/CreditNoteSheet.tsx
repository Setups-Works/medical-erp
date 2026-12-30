/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
"use client";

import type { CreditNotePrintCopy, CreditNotePrintView } from "@marunthagam/api-client";
import { d } from "@marunthagam/billing-engine";
import { formatDate, formatMoney } from "@marunthagam/ui";
import { formatQty } from "@/features/inventory/utils";
import { formatStamp } from "@/features/purchase/utils";
import { amountInWords } from "@/features/sales/printUtils";

const nonZero = (v: string | undefined | null) => !d(v || "0").isZero();

/**
 * The printed credit note (RET-02) on A4, with what CGST Rule 53(1A) lists: supplier, nature of the document, number and
 * date, recipient, the original invoice, taxable value, rate, tax and a signature. Paper, so black on white whatever the
 * theme. Every figure is the API's decimal text; nothing is added up here. globals.css prints only this element.
 */
export function CreditNoteSheet({ view, copy }: { view: CreditNotePrintView; copy: CreditNotePrintCopy | null }) {
  const n = view.note;
  const s = view.supplier;
  if (!n) return null;
  const lines = view.lines ?? [];
  const igst = nonZero(n.igstTotal);
  const goods = lines.some((l) => l.itemName);
  return (
    <article className="invoice-sheet mx-auto text-left text-[12.5px] leading-normal" data-paper="a4" data-testid="credit-note-sheet" style={{ backgroundColor: "white", color: "black", borderColor: "black" }}>
      {copy?.duplicate && (
        <p className="mb-2 text-center font-semibold uppercase tracking-wide" data-testid="scn-duplicate-mark">
          Duplicate copy {copy.copyNo}
          <span className="block text-[11px] font-normal normal-case tracking-normal">
            Printed by {copy.printedByName ?? "staff"} on {formatStamp(copy.printedAt)}
          </span>
        </p>
      )}
      <header className="text-center">
        <h2 className="text-[15px] font-semibold">{s?.tradeName || s?.companyName}</h2>
        {s?.tradeName && s.tradeName !== s.companyName && <p>{s.companyName}</p>}
        <p>{s?.address}</p>
        {s?.phone && <p>Phone {s.phone}</p>}
        {s?.gstin && <p>GSTIN {s.gstin}</p>}
        {view.headerLines && <p className="whitespace-pre-line">{view.headerLines}</p>}
        <p className="mt-1 font-semibold">{view.practice ? "PRACTICE - NOT A CREDIT NOTE" : "CREDIT NOTE"}</p>
      </header>
      <dl className="mt-2 grid grid-cols-2 gap-x-4 border-t border-dashed py-1" style={{ borderColor: "black" }}>
        <Fact label="Credit note no." value={n.creditNoteNo} />
        <Fact label="Date" value={formatDate(n.noteDate)} />
        <Fact label="Customer" value={n.customerName || "Walk-in customer"} />
        {n.customerGstin && <Fact label="Customer GSTIN" value={n.customerGstin} />}
        {view.customerAddress && <Fact label="Address" value={view.customerAddress} />}
        {n.invoice && <Fact label="Against invoice" value={[n.invoice.docNo, n.invoice.docDate ? `dated ${formatDate(n.invoice.docDate)}` : ""].filter(Boolean).join(" ")} />}
        {n.salesReturn && !n.invoice && <Fact label="Against invoice" value="Taken back without the bill. No GST is reduced." />}
        {n.salesReturn && <Fact label="Sales return" value={n.salesReturn.returnNo} />}
        {n.notes && <Fact label="Reason" value={n.notes} />}
      </dl>
      <table className="mt-1 w-full border-t border-dashed" style={{ borderColor: "black" }}>
        <thead>
          <tr className="text-left" style={{ borderBottom: "1px solid black" }}>
            <th className="py-0.5 pr-1 font-semibold">S.</th>
            <th className="py-0.5 pr-1 font-semibold">{goods ? "Item · batch" : "Particulars"}</th>
            {goods && <th className="py-0.5 pr-1 text-right font-semibold">Qty</th>}
            {goods && <th className="py-0.5 pr-1 text-right font-semibold">Rate</th>}
            <th className="py-0.5 pr-1 text-right font-semibold">Taxable</th>
            <th className="py-0.5 pr-1 text-right font-semibold">GST %</th>
            {igst ? (
              <th className="py-0.5 pr-1 text-right font-semibold">IGST</th>
            ) : (
              <>
                <th className="py-0.5 pr-1 text-right font-semibold">CGST</th>
                <th className="py-0.5 pr-1 text-right font-semibold">SGST</th>
              </>
            )}
            <th className="py-0.5 text-right font-semibold">Amount</th>
          </tr>
        </thead>
        <tbody className="font-mono tabular-nums">
          {lines.map((l) => (
            <tr key={l.lineNo} className="align-top">
              <td className="py-0.5 pr-1">{l.lineNo}</td>
              <td className="py-0.5 pr-1 font-sans">
                {l.itemName ?? "Rate difference"}
                {l.batchNo ? ` · ${l.batchNo}` : ""}
              </td>
              {goods && <td className="py-0.5 pr-1 text-right">{formatQty(l.qty)}</td>}
              {goods && <td className="py-0.5 pr-1 text-right">{formatMoney(l.rate)}</td>}
              <td className="py-0.5 pr-1 text-right">{formatMoney(l.taxable)}</td>
              <td className="py-0.5 pr-1 text-right">{formatQty(l.gstRate)}</td>
              {igst ? (
                <td className="py-0.5 pr-1 text-right">{formatMoney(l.igst)}</td>
              ) : (
                <>
                  <td className="py-0.5 pr-1 text-right">{formatMoney(l.cgst)}</td>
                  <td className="py-0.5 pr-1 text-right">{formatMoney(l.sgst)}</td>
                </>
              )}
              <td className="py-0.5 text-right">{formatMoney(l.total)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <dl className="ml-auto mt-1 grid w-fit grid-cols-[auto_auto] gap-x-6 border-t border-dashed pt-1" style={{ borderColor: "black" }}>
        <Total label="Taxable value" value={n.taxableTotal} />
        {nonZero(n.cgstTotal) && <Total label="CGST" value={n.cgstTotal} />}
        {nonZero(n.sgstTotal) && <Total label="SGST" value={n.sgstTotal} />}
        {igst && <Total label="IGST" value={n.igstTotal} />}
        {nonZero(n.cessTotal) && <Total label="Cess" value={n.cessTotal} />}
        {nonZero(n.roundOff) && <Total label="Round off" value={n.roundOff} />}
        <Total label="Credit value" value={n.net} strong />
      </dl>
      <p className="mt-1">{amountInWords(n.net)}</p>
      {n.settleLabel && <p>Settlement: {n.settleLabel}</p>}
      {view.terms && <p className="mt-2 whitespace-pre-line text-[11px]">{view.terms}</p>}
      <footer className="mt-10 text-right">
        <p>For {s?.companyName}</p>
        <p className="mt-8">Authorised signature</p>
      </footer>
    </article>
  );
}

function Fact({ label, value }: { label: string; value?: string }) {
  return (
    <div className="flex gap-1">
      <dt>{label}</dt>
      <dd className="min-w-0 break-words font-semibold">{value}</dd>
    </div>
  );
}

function Total({ label, value, strong }: { label: string; value?: string; strong?: boolean }) {
  return (
    <>
      <dt className={strong ? "font-semibold" : undefined}>{label}</dt>
      <dd className={`text-right font-mono tabular-nums ${strong ? "font-semibold" : ""}`}>{formatMoney(value)}</dd>
    </>
  );
}
