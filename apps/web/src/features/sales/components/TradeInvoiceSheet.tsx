/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
"use client";

import type { ReactNode } from "react";
import type { SalesInvoiceDetailLine, SalesPrintCopy, SalesPrintTrade, SalesPrintView } from "@marunthagam/api-client";
import { formatDate, formatMoney } from "@marunthagam/ui";
import { formatQty } from "@/features/inventory/utils";
import { formatStamp } from "@/features/purchase/utils";
import { withFreeGoods } from "../freeGoods";
import { PAPER_PAGE, amountInWords, billTitle, expiryMonth, tradePages, verifyPath } from "../printUtils";
import { InvoiceQr } from "./InvoiceQr";
import { publicWebOrigin } from "@/lib/publicAddress";

type TradeLine = NonNullable<SalesPrintTrade["lines"]>[number];
type Column = { title: string; width?: string; right?: boolean; value: (l: SalesInvoiceDetailLine, t: TradeLine | undefined) => ReactNode };

const ROW_MM = 5;
const INK = { borderColor: "black" };
/** The form prints bare figures in its narrow columns, with the thousands grouped. */
const plainMoney = (amount: string | undefined | null) => formatMoney(amount).replace("₹", "");
const isZero = (amount: string | undefined | null) => Number(amount ?? 0) === 0;

/**
 * The wholesale invoice as the trade prints it (DOC-07): one ruled A4 form with the seller, the buyer, the document box, the
 * goods, the GST table, the totals, the bank details and the signature, on as many pages as the goods need. The PDF sent by
 * message (`TradeInvoicePdf` in the API) draws the same form from the same facts. Every figure is the API's text; only free
 * goods are moved onto the line they came with (`withFreeGoods`). Black on white whatever the theme, because it is paper.
 */
export function TradeInvoiceSheet({ view, trade, copy, token, logoUrl, copyLabel }: { view: SalesPrintView; trade: SalesPrintTrade; copy: SalesPrintCopy | null; token: string | null; logoUrl?: string | null; copyLabel?: string | null }) {
  if (!view.invoice) return null;
  const inv = withFreeGoods(view.invoice);
  const show = (code: string) => !view.design || (view.design.fields ?? []).includes(code);
  const head = view.letterhead;
  const t = inv.totals;
  const extras = new Map((trade.lines ?? []).map((l) => [l.lineNo, l]));
  const serial = new Map((inv.lines ?? []).map((l, i) => [l.lineNo, i + 1]));
  const columns = tradeColumns(show, inv.billOfSupply ?? false, serial);
  const pages = tradePages(inv.lines ?? []);
  const seller = head?.tradeName || head?.companyName;
  const terms = show("TERMS") ? view.design?.terms || view.wording?.terms : null;
  const declaration = show("DECLARATION") ? view.wording?.declaration : null;
  const bank = show("BANK_DETAILS") ? view.wording?.bankDetails : null;
  const web = publicWebOrigin();
  const verify = token && show("VERIFY_QR") && !view.practice && web ? `${web}${verifyPath(token)}` : null;
  const credited = !isZero(trade.creditNotes);

  return pages.map((page, index) => (
    <article
      key={index}
      className={`invoice-sheet mx-auto text-left text-[11.5px] leading-snug ${index > 0 ? "mt-6 break-before-page" : ""}`}
      data-paper={PAPER_PAGE.A4}
      data-testid="invoice-sheet"
      data-layout="trade"
      style={{ backgroundColor: "white", color: "black", borderColor: "black" }}
    >
      {(copy?.duplicate || copyLabel) && (
        <p className="mb-1 flex justify-between text-[11px]">
          <span className="font-semibold uppercase" data-testid={copyLabel ? "sheet-copy-label" : undefined}>{copyLabel}</span>
          {copy?.duplicate && (
            <span data-testid="duplicate-mark">
              <strong className="uppercase">Duplicate copy {copy.copyNo}</strong> · Reprinted by {copy.printedByName ?? "staff"} on {formatStamp(copy.printedAt)}
            </span>
          )}
        </p>
      )}
      <div className="border" style={INK}>
        <header className="flex min-h-[26mm] justify-between gap-4 border-b px-2 py-1.5" style={INK}>
          <div className="flex min-w-0 gap-3">
            {show("LOGO") && logoUrl && (
              // A blob URL of the business's own logo: next/image can't optimise it.
              // eslint-disable-next-line @next/next/no-img-element
              <img src={logoUrl} alt="" className="max-h-16 object-contain" data-testid="sheet-logo" />
            )}
            <div className="min-w-0">
              <h2 className="text-[16px] font-semibold">{seller}</h2>
              <p>{head?.branchAddress || head?.companyAddress}</p>
              {(head?.branchPhone || head?.companyPhone) && <p>Phone: {head?.branchPhone || head?.companyPhone}</p>}
              {head?.companyEmail && <p>Email: {head.companyEmail}</p>}
              {show("HEADER_LINES") && view.wording?.headerLines && <p className="whitespace-pre-line" data-testid="sheet-header-lines">{view.wording.headerLines}</p>}
            </div>
          </div>
          <dl className="w-[62mm] shrink-0">
            {head?.gstin && <Fact label="GST No" value={head.gstin} />}
            {show("DRUG_LICENCE") && inv.sellerDl && <Fact label="DL No" value={inv.sellerDl} />}
            {head?.billStatement && <p data-testid="sheet-bill-statement">{head.billStatement}</p>}
          </dl>
        </header>

        <div className="grid min-h-[34mm] grid-cols-[1fr_78mm] border-b" style={INK}>
          <dl className="min-w-0 px-2 py-1 [&_dt]:w-[25mm]" data-testid="sheet-buyer">
            {trade.buyerCode && <Fact label="Customer code" value={trade.buyerCode} />}
            <p className="text-[12.5px] font-semibold">{inv.customer?.name || "Customer"}</p>
            <p>{trade.buyerAddress}</p>
            <div className="grid grid-cols-2">
              <Fact label="Pin" value={trade.buyerPincode} />
              <Fact label="Mob" value={trade.buyerPhone} />
            </div>
            {show("DRUG_LICENCE") && <Fact label="DL No" value={trade.buyerLicences} />}
            <Fact label="GST No" value={inv.customer?.gstin} />
            <Fact label="Place of supply" value={trade.placeOfSupply} />
          </dl>
          <dl className="border-l px-2 py-1" style={INK} data-testid="sheet-document">
            <div className="flex items-baseline justify-between">
              <span />
              <p className="text-[13px] font-semibold" data-testid="sheet-title">{billTitle(view)}</p>
              <span data-testid="sheet-page">Page {index + 1} / {pages.length}</span>
            </div>
            <Fact label="Inv No" value={<strong data-testid="sheet-doc-no">{inv.docNo}</strong>} />
            <Fact label="Date" value={formatDate(inv.docDate)} />
            <Fact label="Due date" value={<strong data-testid="sheet-due-date">{formatDate(trade.dueDate)}</strong>} />
            {show("SALESMAN") && <Fact label="Sales agent" value={trade.salesAgent} />}
            {show("SALESMAN") && <Fact label="Cell" value={trade.salesAgentPhone} />}
            {trade.orderNo && <Fact label="Order No" value={[trade.orderNo, trade.orderDate && formatDate(trade.orderDate)].filter(Boolean).join(" · ")} />}
            {show("TRANSPORT") && <Fact label="Transport" value={[trade.transporter, trade.vehicleNo].filter(Boolean).join(", ")} />}
            {show("TRANSPORT") && <Fact label="Cases" value={trade.cases} />}
            {show("TRANSPORT") && trade.lrNo && <Fact label="L.R. No" value={[trade.lrNo, trade.lrDate && formatDate(trade.lrDate)].filter(Boolean).join(" · ")} />}
          </dl>
        </div>

        <table className="w-full table-fixed border-collapse text-[11px]" data-testid="sheet-goods">
          <thead>
            <tr className="border-b" style={INK}>
              {columns.map((c, i) => (
                <th key={c.title} className={`px-0.5 py-1 text-center font-semibold ${i > 0 ? "border-l" : ""}`} style={{ ...INK, width: c.width }}>{c.title}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {page.lines.map((l) => (
              <tr key={l.id} className="align-top" style={{ height: `${ROW_MM}mm` }}>
                {columns.map((c, i) => (
                  <td key={c.title} className={`break-words px-0.5 pt-0.5 ${c.right ? "text-right" : ""} ${i > 0 ? "border-l" : ""}`} style={INK}>{c.value(l, extras.get(l.lineNo))}</td>
                ))}
              </tr>
            ))}
            {/* The column lines run to the foot of the form, like the pre-printed paper. */}
            <tr aria-hidden="true" style={{ height: `${page.free * ROW_MM}mm` }}>
              {columns.map((c, i) => <td key={c.title} className={i > 0 ? "border-l" : ""} style={INK} />)}
            </tr>
          </tbody>
        </table>

        {index < pages.length - 1 ? (
          <p className="border-t px-2 py-1 text-right" style={INK}>Continued on page {index + 2}</p>
        ) : (
          <>
            <div className="grid grid-cols-[1fr_66mm] border-t" style={INK}>
              <div className="flex min-w-0 flex-col">
                <p className="flex gap-10 px-2 py-1">
                  <span>Total Qty: {formatQty(trade.totalQty)}</span>
                  <span>Total Items: {inv.lines?.length ?? 0}</span>
                </p>
                {show("TAX_SUMMARY") && !inv.billOfSupply && <GstTable view={view} rates={trade.gstRates ?? []} />}
                {show("OUTSTANDING") && trade.outstanding != null && (
                  <p className="mt-auto flex gap-10 px-2 py-1" data-testid="sheet-outstanding">
                    <span>Total Outstandings: {plainMoney(trade.outstanding)}</span>
                    <span>Due bills: {trade.dueBills}</span>
                  </p>
                )}
              </div>
              <dl className="flex flex-col border-l" style={INK}>
                <div className="px-2 py-1">
                  <Total label="Sub total" value={t?.gross} />
                  <Total label="Discount" value={t?.discount} />
                  {!inv.billOfSupply && <Total label="Tax amount" value={t?.tax} />}
                  <Total label="Freight" value={trade.freight} />
                  {(trade.charges ?? []).map((c) => <Total key={c.kind} label={c.label ?? ""} value={c.amount} />)}
                  {!isZero(trade.tcs) && <Total label="TCS" value={trade.tcs} />}
                  {!credited && <Total label="Credit note" value={trade.creditNotes} />}
                  <Total label="Round off" value={t?.roundOff} />
                </div>
                <div className="mt-auto flex items-baseline justify-between border-t px-2 py-1 font-semibold" style={INK}>
                  <dt className="text-[13px]">Net amount</dt>
                  <dd className="text-[16px]" data-testid="sheet-total">{formatMoney(t?.net)}</dd>
                </div>
              </dl>
            </div>
            <p className="flex justify-between gap-4 border-t px-2 py-1" style={INK}>
              <span className="font-semibold" data-testid="sheet-words">{amountInWords(t?.net)}</span>
              {/* The invoice's own total never changes: credit notes are separate documents. */}
              {credited && <span data-testid="sheet-credited">Less credit notes {plainMoney(trade.creditNotes)}, payable {plainMoney(trade.payable)}</span>}
            </p>
            <div className="grid min-h-[26mm] grid-cols-[1fr_66mm] border-t" style={INK}>
              <div className="flex justify-between gap-3 px-2 py-1">
                <div className="min-w-0" data-testid="sheet-bank">
                  {bank && <p className="font-semibold">BANK DETAILS:</p>}
                  {bank && <p className="whitespace-pre-line pl-2">{bank}</p>}
                </div>
                <div className="flex shrink-0 gap-2 text-center text-[11px]">
                  {show("UPI_QR") && view.upiUri && <Qr id="sheet-upi" value={view.upiUri} label="Scan to pay by UPI" caption="Pay by UPI" />}
                  {verify && <Qr id="sheet-verify" value={verify} label="Scan to verify this invoice" caption="Verify" />}
                  {view.einvoice?.signedQr && <Qr id="sheet-signed-qr" value={view.einvoice.signedQr} label="Government e-invoice QR code" caption="E-invoice" />}
                </div>
              </div>
              <div className="flex flex-col justify-between border-l px-2 py-1" style={INK}>
                {show("SIGNATURE") && <p className="font-semibold">For {seller}</p>}
                {show("SIGNATURE") && <p className="text-right" data-testid="sheet-signature">Authorised Signatory</p>}
              </div>
            </div>
          </>
        )}
      </div>
      {index === pages.length - 1 && (
        <footer className="mt-1 flex justify-between gap-4 text-[11px]">
          <div className="min-w-0" data-testid="sheet-wording">
            {view.einvoice?.irn && (
              <p className="break-all" data-testid="sheet-einvoice">
                IRN {view.einvoice.irn}
                {view.einvoice.ackNo ? ` · Ack no. ${view.einvoice.ackNo}` : ""}
                {view.einvoice.ackAt ? ` · ${formatStamp(view.einvoice.ackAt)}` : ""}
              </p>
            )}
            {terms && <p className="whitespace-pre-line">Terms &amp; Conditions: {terms}</p>}
            {declaration && <p className="whitespace-pre-line">{declaration}</p>}
            {show("VERIFY_QR") && !token && <p className="print-controls" data-testid="qr-pending">Verification QR is added when you print</p>}
          </div>
          <span className="shrink-0">E. &amp; O.E.</span>
        </footer>
      )}
    </article>
  ));
}

function tradeColumns(show: (code: string) => boolean, billOfSupply: boolean, serial: Map<number | undefined, number>): Column[] {
  const all: (Column | false)[] = [
    { title: "No", width: "6mm", right: true, value: (l) => serial.get(l.lineNo) },
    { title: "Product name", value: (l) => l.itemName },
    show("PACK") && { title: "Pack", width: "13mm", value: (_, t) => t?.pack },
    show("MANUFACTURER") && { title: "Mfr", width: "9mm", value: (_, t) => <span title={t?.makerName}>{t?.maker}</span> },
    show("BATCH_EXPIRY") && { title: "Batch", width: "18mm", value: (l) => l.batchNo },
    show("BATCH_EXPIRY") && { title: "Exp", width: "10mm", value: (l) => expiryMonth(l.expiryDate) },
    show("MRP") && { title: "MRP", width: "14mm", right: true, value: (l) => plainMoney(l.mrp) },
    { title: "Qty", width: "10mm", right: true, value: (l) => formatQty(l.qty) },
    { title: "Free", width: "8mm", right: true, value: (l) => (isZero(l.freeQty) ? "" : formatQty(l.freeQty)) },
    { title: "Rate", width: "14mm", right: true, value: (l) => plainMoney(l.rate) },
    show("DISCOUNT") && { title: "Disc", width: "11mm", right: true, value: (l) => (isZero(l.discount) ? "" : plainMoney(l.discount)) },
    show("GST_RATE") && !billOfSupply && { title: "GST%", width: "9mm", right: true, value: (l) => `${formatQty(l.gstRate)}%` },
    { title: "Amount", width: "18mm", right: true, value: (_, t) => plainMoney(t?.amount) },
    show("HSN") && { title: "HSN", width: "17mm", value: (l) => l.hsnCode },
  ];
  return all.filter((c) => c !== false);
}

/** One column per GST rate the business has, filled for the rates on this invoice. */
function GstTable({ view, rates }: { view: SalesPrintView; rates: string[] }) {
  const byRate = new Map((view.taxSummary ?? []).map((r) => [Number(r.gstRate), r]));
  const rows = [["Sales", "taxable"], ["IGST", "igst"], ["CGST", "cgst"], ["SGST", "sgst"]] as const;
  return (
    <table className="w-full table-fixed border-collapse border-y text-[11px]" style={INK} data-testid="sheet-gst-summary">
      <thead>
        <tr>
          <th className="w-[14mm]" />
          {rates.map((r) => <th key={r} className="border-l py-0.5 text-center font-semibold" style={INK}>GST-{formatQty(r)}%</th>)}
        </tr>
      </thead>
      <tbody>
        {rows.map(([label, key]) => (
          <tr key={key} className="border-t" style={INK}>
            <th className="px-1 py-0.5 text-left font-semibold">{label}</th>
            {rates.map((r) => {
              const amount = byRate.get(Number(r))?.[key];
              return <td key={r} className="border-l px-1 text-right" style={INK}>{isZero(amount) ? "" : plainMoney(amount)}</td>;
            })}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function Qr({ id, value, label, caption }: { id: string; value: string; label: string; caption: string }) {
  return (
    <figure data-testid={id}>
      <InvoiceQr value={value} size={78} label={label} />
      <figcaption>{caption}</figcaption>
    </figure>
  );
}

function Fact({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="flex gap-1">
      <dt className="w-[20mm] shrink-0">{label}</dt>
      <dd className="min-w-0 break-words">: {value}</dd>
    </div>
  );
}

function Total({ label, value }: { label: string; value: string | undefined }) {
  return (
    <div className="flex justify-between">
      <dt>{label}</dt>
      <dd>{plainMoney(value)}</dd>
    </div>
  );
}
