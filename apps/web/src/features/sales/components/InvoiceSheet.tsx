"use client";

import type { SalesPrintCopy, SalesPrintTaxRow, SalesPrintView } from "@meno/api-client";
import { formatDate, formatMoney } from "@meno/ui";
import { formatQty } from "@/features/inventory/utils";
import { formatStamp } from "@/features/purchase/utils";
import { PAPER_PAGE, amountInWords, isThermal, verifyPath } from "../printUtils";
import { InvoiceQr } from "./InvoiceQr";

const SIGNED = (rows: SalesPrintTaxRow[] | undefined, key: "cgst" | "sgst" | "igst") => (rows ?? []).some((r) => Number(r[key] ?? 0) !== 0);

/**
 * The printed bill (POS-10, POS-25, POS-27) in one of the tenant's print layouts: a roll (2 or 3 inch) or a sheet (A4,
 * A5). It is paper, so it is black on white whatever the screen theme. Every figure is the API's decimal text; the GST
 * summary and the totals come from the API, nothing is added up here. A reprint carries "Duplicate copy" with its
 * number, who printed it and when; the QR opens the public verification page. The Printing rules in globals.css print
 * only this element.
 */
export function InvoiceSheet({ view, template, copy, token }: { view: SalesPrintView; template: string; copy: SalesPrintCopy | null; token: string | null }) {
  const inv = view.invoice;
  const head = view.letterhead;
  const t = inv?.totals;
  const thermal = isThermal(template);
  const qrValue = token && typeof window !== "undefined" ? `${window.location.origin}${verifyPath(token)}` : null;
  const showIgst = SIGNED(view.taxSummary, "igst");
  const gstTitle = inv?.billOfSupply ? "BILL OF SUPPLY" : "TAX INVOICE";
  const rows = view.taxSummary ?? [];
  const rule = "border-t border-dashed";
  if (!inv) return null;

  return (
    <article
      className={`invoice-sheet mx-auto text-left ${thermal ? "text-[11px] leading-snug" : "text-[12.5px] leading-normal"}`}
      data-paper={PAPER_PAGE[template] ?? "a4"}
      data-testid="invoice-sheet"
      style={{ backgroundColor: "white", color: "black", borderColor: "black" }}
    >
      {copy?.duplicate && (
        <p className="mb-2 text-center font-semibold uppercase tracking-wide" data-testid="duplicate-mark">
          Duplicate copy {copy.copyNo}
          <span className="block text-[11px] font-normal normal-case tracking-normal">
            Reprinted by {copy.printedByName ?? "staff"} on {formatStamp(copy.printedAt)}
          </span>
        </p>
      )}
      <header className="text-center">
        <h2 className="text-[15px] font-semibold">{head?.tradeName || head?.companyName}</h2>
        {head?.tradeName && head.companyName && head.tradeName !== head.companyName && <p>{head.companyName}</p>}
        <p>{head?.branchAddress || head?.companyAddress}</p>
        {(head?.branchPhone || head?.companyPhone) && <p>Phone {head?.branchPhone || head?.companyPhone}</p>}
        {head?.gstin && <p>GSTIN {head.gstin}</p>}
        {inv.sellerDl && <p>Drug licence {inv.sellerDl}</p>}
        {view.wording?.headerLines && <p className="whitespace-pre-line" data-testid="sheet-header-lines">{view.wording.headerLines}</p>}
        <p className="mt-1 font-semibold">{gstTitle}</p>
      </header>

      <dl className={`mt-2 grid ${thermal ? "grid-cols-1" : "grid-cols-2"} gap-x-4 ${rule} py-1`} style={{ borderColor: "black" }}>
        <div className="flex gap-1">
          <dt>Invoice no.</dt>
          <dd className="font-mono font-semibold" data-testid="sheet-doc-no">{inv.docNo}</dd>
        </div>
        <div className="flex gap-1">
          <dt>Date</dt>
          <dd className="font-mono">{formatDate(inv.docDate)}</dd>
        </div>
        <div className="flex gap-1">
          <dt>Customer</dt>
          <dd>{inv.customer?.name || "Walk-in customer"}</dd>
        </div>
        {inv.customer?.gstin && (
          <div className="flex gap-1">
            <dt>GSTIN</dt>
            <dd className="font-mono">{inv.customer.gstin}</dd>
          </div>
        )}
        {inv.buyerDl && (
          <div className="flex gap-1">
            <dt>Buyer DL</dt>
            <dd className="font-mono">{inv.buyerDl}</dd>
          </div>
        )}
        {inv.paymentMode && (
          <div className="flex gap-1">
            <dt>Payment</dt>
            <dd>{inv.paymentMode}</dd>
          </div>
        )}
      </dl>

      <table className={`w-full ${rule} mt-1`} style={{ borderColor: "black" }}>
        <thead>
          <tr className="text-left" style={{ borderBottom: "1px solid black" }}>
            <th className="py-0.5 pr-1 font-semibold">{thermal ? "Item" : "S."}</th>
            {!thermal && <th className="py-0.5 pr-1 font-semibold">Item · batch · expiry</th>}
            <th className="py-0.5 pr-1 text-right font-semibold">Qty</th>
            {!thermal && <th className="py-0.5 pr-1 text-right font-semibold">MRP</th>}
            <th className="py-0.5 pr-1 text-right font-semibold">Rate</th>
            {!thermal && <th className="py-0.5 pr-1 text-right font-semibold">Disc</th>}
            {!thermal && <th className="py-0.5 pr-1 text-right font-semibold">GST %</th>}
            <th className="py-0.5 text-right font-semibold">Amount</th>
          </tr>
        </thead>
        <tbody>
          {(inv.lines ?? []).map((l) => (
            <tr key={l.id} className="align-top">
              {thermal ? (
                <td className="py-0.5 pr-1">
                  {l.itemName}
                  <span className="block text-[11px]">
                    {l.batchNo ? `B ${l.batchNo}` : ""}
                    {l.expiryDate ? ` · Exp ${formatDate(l.expiryDate)}` : ""}
                  </span>
                </td>
              ) : (
                <>
                  <td className="py-0.5 pr-1 font-mono">{l.lineNo}</td>
                  <td className="py-0.5 pr-1">
                    {l.itemName}
                    <span className="block text-[11px]">
                      {l.batchNo ? `Batch ${l.batchNo}` : ""}
                      {l.expiryDate ? ` · Exp ${formatDate(l.expiryDate)}` : ""}
                    </span>
                  </td>
                </>
              )}
              <td className="py-0.5 pr-1 text-right font-mono">
                {formatQty(l.qty)}
                {Number(l.freeQty ?? 0) > 0 ? ` +${formatQty(l.freeQty)}` : ""}
              </td>
              {!thermal && <td className="py-0.5 pr-1 text-right font-mono">{formatMoney(l.mrp)}</td>}
              <td className="py-0.5 pr-1 text-right font-mono">{formatMoney(l.rate)}</td>
              {!thermal && <td className="py-0.5 pr-1 text-right font-mono">{Number(l.discount ?? 0) !== 0 ? formatMoney(l.discount) : ""}</td>}
              {!thermal && <td className="py-0.5 pr-1 text-right font-mono">{formatMoney(l.gstRate)}</td>}
              <td className="py-0.5 text-right font-mono">{formatMoney(l.lineTotal)}</td>
            </tr>
          ))}
        </tbody>
      </table>

      {rows.length > 0 && !inv.billOfSupply && (
        <table className={`mt-1 w-full ${rule}`} style={{ borderColor: "black" }} data-testid="sheet-gst-summary">
          <thead>
            <tr className="text-right">
              <th className="py-0.5 pr-1 text-left font-semibold">GST %</th>
              <th className="py-0.5 pr-1 font-semibold">Taxable</th>
              <th className="py-0.5 pr-1 font-semibold">CGST</th>
              <th className="py-0.5 pr-1 font-semibold">SGST</th>
              {showIgst && <th className="py-0.5 font-semibold">IGST</th>}
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.gstRate} className="text-right font-mono">
                <td className="py-0.5 pr-1 text-left">{r.gstRate}</td>
                <td className="py-0.5 pr-1">{formatMoney(r.taxable)}</td>
                <td className="py-0.5 pr-1">{formatMoney(r.cgst)}</td>
                <td className="py-0.5 pr-1">{formatMoney(r.sgst)}</td>
                {showIgst && <td className="py-0.5">{formatMoney(r.igst)}</td>}
              </tr>
            ))}
          </tbody>
        </table>
      )}

      <dl className={`mt-1 ml-auto w-full max-w-[16rem] ${rule} pt-1 font-mono`} style={{ borderColor: "black" }}>
        <Total label="Sub total" value={t?.gross} />
        {Number(t?.discount ?? 0) !== 0 && <Total label="Discount" value={t?.discount} />}
        {!inv.billOfSupply && <Total label="Taxable value" value={t?.taxable} />}
        {!inv.billOfSupply && <Total label="GST" value={t?.tax} />}
        {Number(t?.roundOff ?? 0) !== 0 && <Total label="Round off" value={t?.roundOff} />}
        <div className="flex justify-between border-t pt-0.5 text-[13.5px] font-semibold" style={{ borderColor: "black" }}>
          <dt>Total</dt>
          <dd data-testid="sheet-total">{formatMoney(t?.net)}</dd>
        </div>
      </dl>
      <p className="mt-1" data-testid="sheet-words">{amountInWords(t?.net)}</p>

      {view.einvoice?.irn && (
        <div className={`mt-2 flex items-start justify-between gap-3 ${rule} pt-1`} style={{ borderColor: "black" }} data-testid="sheet-einvoice">
          <div className="min-w-0 break-all text-[11px]">
            <p className="font-semibold">E-invoice</p>
            <p>
              IRN <span className="font-mono">{view.einvoice.irn}</span>
            </p>
            {view.einvoice.ackNo && (
              <p>
                Ack no. <span className="font-mono">{view.einvoice.ackNo}</span>
                {view.einvoice.ackAt ? ` · ${formatStamp(view.einvoice.ackAt)}` : ""}
              </p>
            )}
          </div>
          {view.einvoice.signedQr && <InvoiceQr value={view.einvoice.signedQr} size={thermal ? 80 : 96} label="Government e-invoice QR code" />}
        </div>
      )}
      {(view.wording?.terms || view.wording?.declaration || (view.wording?.bankDetails && inv.saleType !== "RETAIL")) && (
        <div className={`mt-2 ${rule} pt-1 text-[11px]`} style={{ borderColor: "black" }} data-testid="sheet-wording">
          {view.wording?.terms && <p className="whitespace-pre-line">{view.wording.terms}</p>}
          {view.wording?.bankDetails && inv.saleType !== "RETAIL" && <p className="whitespace-pre-line">{view.wording.bankDetails}</p>}
          {view.wording?.declaration && <p className="whitespace-pre-line">{view.wording.declaration}</p>}
        </div>
      )}

      <footer className={`mt-2 flex items-end justify-between gap-3 ${rule} pt-2`} style={{ borderColor: "black" }}>
        <div className="min-w-0">
          {inv.pharmacistName && (
            <p>
              Pharmacist {inv.pharmacistName}
              {inv.pharmacistRegNo ? ` · Reg. ${inv.pharmacistRegNo}` : ""}
            </p>
          )}
          <p className="text-[11px]">E. &amp; O.E.</p>
          {!copy && <p className="text-[11px]">Original</p>}
        </div>
        <div className="flex shrink-0 items-end gap-2">
          {view.upiUri && (
            <figure className="text-center text-[11px]" data-testid="sheet-upi">
              <InvoiceQr value={view.upiUri} size={thermal ? 72 : 88} label="Scan to pay by UPI" />
              <figcaption>Pay by UPI</figcaption>
            </figure>
          )}
          {qrValue ? (
            <figure className="text-center text-[11px]" data-testid="sheet-verify">
              <InvoiceQr value={qrValue} size={thermal ? 72 : 88} label="Scan to verify this invoice" />
              <figcaption>Verify</figcaption>
            </figure>
          ) : (
            <span className="text-[11px]" data-testid="qr-pending">Verification QR is added when you print</span>
          )}
        </div>
      </footer>
    </article>
  );
}

function Total({ label, value }: { label: string; value: string | undefined }) {
  return (
    <div className="flex justify-between">
      <dt>{label}</dt>
      <dd>{formatMoney(value)}</dd>
    </div>
  );
}
