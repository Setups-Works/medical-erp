/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
"use client";

import type { TransferInvoice } from "@marunthagam/api-client";
import { formatDate, formatMoney } from "@marunthagam/ui";
import { amountInWords } from "@/features/sales/printUtils";

/**
 * One copy of the tax invoice of a transfer between two GSTINs, on A4, with what CGST Rule 46 lists. Paper, so black on white
 * whatever the theme. Every figure is the API's decimal text; nothing is added up here. globals.css prints only this element.
 */
export function TransferInvoiceSheet({ invoice: v, copy }: { invoice: TransferInvoice; copy: string }) {
  const line = { borderColor: "black" };
  return (
    <article className="invoice-sheet mx-auto text-left text-[12.5px] leading-normal" data-paper="a4" data-testid="tti-sheet" style={{ backgroundColor: "white", color: "black", borderColor: "black" }}>
      <p className="text-right text-[11px] uppercase">{copy}</p>
      {v.status === "CANCELLED" && <p className="text-center font-semibold">CANCELLED: {v.cancelReason}</p>}
      <h2 className="text-center text-[15px] font-semibold">TAX INVOICE</h2>
      <p className="text-center text-[11px]">Stock transfer between two GST registrations</p>
      <dl className="mt-2 grid grid-cols-2 gap-x-4 border-t border-dashed py-1" style={line}>
        <Fact label="Invoice no." value={v.docNo} />
        <Fact label="Date" value={formatDate(v.docDate)} />
        <Fact label="Transfer challan" value={v.transferNo} />
        <Fact label="Place of supply (state code)" value={v.placeOfSupply} />
        <Fact label="Reverse charge" value="No" />
      </dl>
      <div className="grid grid-cols-2 gap-x-4 border-t border-dashed py-1" style={line}>
        {([["From", v.from], ["To", v.to]] as const).map(([label, p]) => (
          <div key={label}>
            <p>{label}</p>
            <p className="font-semibold">{p?.name}</p>
            <p>{p?.address}</p>
            <p>GSTIN {p?.gstin}</p>
          </div>
        ))}
      </div>
      <table className="w-full border-t border-dashed" style={line}>
        <thead>
          <tr className="text-left" style={{ borderBottom: "1px solid black" }}>
            {["S.", "Item · batch · expiry", "HSN"].map((h) => (
              <th key={h} className="py-0.5 pr-1 font-semibold">
                {h}
              </th>
            ))}
            {["Qty", "Rate", "Taxable", "GST %", ...(v.interState ? ["IGST"] : ["CGST", "SGST"])].map((h) => (
              <th key={h} className="py-0.5 pr-1 text-right font-semibold">
                {h}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="font-mono tabular-nums">
          {(v.lines ?? []).map((l) => (
            <tr key={l.lineNo} className="align-top">
              <td className="py-0.5 pr-1">{l.lineNo}</td>
              <td className="py-0.5 pr-1 font-sans">{`${l.itemName} · ${l.batchNo} · ${formatDate(l.expiry)}`}</td>
              <td className="py-0.5 pr-1">{l.hsn}</td>
              <td className="py-0.5 pr-1 text-right">{l.qty}</td>
              <td className="py-0.5 pr-1 text-right">{formatMoney(l.rate)}</td>
              <td className="py-0.5 pr-1 text-right">{formatMoney(l.taxable)}</td>
              <td className="py-0.5 pr-1 text-right">{l.gstRate}</td>
              {(v.interState ? [l.igst] : [l.cgst, l.sgst]).map((t, i) => (
                <td key={i} className="py-0.5 pr-1 text-right">
                  {formatMoney(t)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      <dl className="ml-auto mt-1 grid w-fit grid-cols-[auto_auto] gap-x-6 border-t border-dashed pt-1" style={line}>
        <Total label="Taxable value" value={v.taxableTotal} />
        {v.interState ? (
          <Total label="IGST" value={v.igstTotal} />
        ) : (
          <>
            <Total label="CGST" value={v.cgstTotal} />
            <Total label="SGST" value={v.sgstTotal} />
          </>
        )}
        <Total label="Invoice total" value={v.grandTotal} strong />
      </dl>
      <p className="mt-1">{amountInWords(v.grandTotal)}</p>
      <footer className="mt-10 text-right">
        <p>For {v.from?.name}</p>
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
