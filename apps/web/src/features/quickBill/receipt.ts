/**
 * The bill as a narrow paper roll of plain text (MOB-06), for a Bluetooth receipt printer and for sharing. Printed
 * papers stay in English (ADR-0025). Every figure is the API's decimal text; nothing is added up here. It carries what
 * the printed invoice carries, except the QR codes.
 */
import type { SalesPrintCopy, SalesPrintView } from "@marunthagam/api-client";
import { formatDate, formatMoney } from "@marunthagam/ui";
import { formatQty } from "@/features/inventory/utils";
import { amountInWords, verifyPath } from "@/features/sales/printUtils";

/** `center` and `bold` are for the printer; shared text ignores them. */
export type ReceiptLine = { text: string; center?: boolean; bold?: boolean };

/** Printers have only plain characters in their built-in fonts. */
export const plain = (text: string): string =>
  text.replaceAll("₹", "Rs ").replaceAll(/[·–—]/g, "-").replaceAll("×", "x").replaceAll(/[’‘]/g, "'").replace(/[\u00a0\u202f]/g, " ").replace(/[^\x20-\x7e]/g, "?");

const money = (value: string | undefined) => plain(formatMoney(value).replace("₹", ""));

/** Words wrapped to the paper; a word longer than a line is cut. */
export function wrap(text: string, columns: number): string[] {
  const out: string[] = [];
  for (const paragraph of text.split("\n")) {
    let line = "";
    for (let word of plain(paragraph).split(" ").filter(Boolean)) {
      if (line && line.length + 1 + word.length > columns) {
        out.push(line);
        line = "";
      }
      while (word.length > columns) {
        out.push(word.slice(0, columns));
        word = word.slice(columns);
      }
      line = line ? `${line} ${word}` : word;
    }
    if (line) out.push(line);
  }
  return out;
}

/** Label on the left, amount on the right; the amount is never cut. */
export function pair(left: string, right: string, columns: number): string {
  const r = plain(right);
  const l = plain(left).slice(0, Math.max(0, columns - r.length - 1));
  return l + " ".repeat(Math.max(1, columns - l.length - r.length)) + r;
}

export function receiptLines(view: SalesPrintView, copy: SalesPrintCopy | null, columns: number, options: { changeDue?: string; verifyOrigin?: string; token?: string } = {}): ReceiptLine[] {
  const inv = view.invoice;
  if (!inv) return [];
  const head = view.letterhead;
  const t = inv.totals;
  const show = (code: string) => !view.design || (view.design.fields ?? []).includes(code);
  const out: ReceiptLine[] = [];
  const add = (text: string | undefined | null, style: Omit<ReceiptLine, "text"> = {}) => {
    if (text) out.push(...wrap(text, columns).map((line) => ({ text: line, ...style })));
  };
  const two = (left: string, right: string, bold?: boolean) => out.push({ text: pair(left, right, columns), bold });
  const rule = () => out.push({ text: "-".repeat(columns) });
  const centre = { center: true };

  if (copy?.duplicate) add(`Duplicate copy ${copy.copyNo}`, { center: true, bold: true });
  add(head?.tradeName || head?.companyName, { center: true, bold: true });
  if (head?.tradeName && head.companyName !== head.tradeName) add(head.companyName, centre);
  add(head?.branchAddress || head?.companyAddress, centre);
  const phone = head?.branchPhone || head?.companyPhone;
  if (phone) add(`Phone ${phone}`, centre);
  if (head?.gstin) add(`GSTIN ${head.gstin}`, centre);
  if (show("DRUG_LICENCE") && inv.sellerDl) add(`Drug licence ${inv.sellerDl}`, centre);
  if (show("HEADER_LINES")) add(view.wording?.headerLines, centre);
  add(view.practice ? "PRACTICE - NOT A TAX INVOICE" : inv.billOfSupply ? "BILL OF SUPPLY" : "TAX INVOICE", { center: true, bold: true });
  rule();
  two(`No. ${inv.docNo ?? ""}`, inv.docDate ? plain(formatDate(inv.docDate)) : "");
  add(`Customer: ${inv.customer?.name || "Walk-in customer"}`);
  if (inv.customer?.gstin) add(`Customer GSTIN ${inv.customer.gstin}`);
  if (inv.counter?.doctorName) add(`Doctor: ${inv.counter.doctorName}`);
  if (inv.paymentMode) add(`Paid by ${inv.paymentMode}`);
  rule();
  for (const l of inv.lines ?? []) {
    add(l.itemName);
    if (show("BATCH_EXPIRY") && (l.batchNo || l.expiryDate)) add([l.batchNo ? `B ${l.batchNo}` : "", l.expiryDate ? `Exp ${formatDate(l.expiryDate)}` : ""].filter(Boolean).join(" "));
    two(`  ${formatQty(l.qty)} x ${money(l.rate)}`, money(l.lineTotal));
  }
  for (const s of inv.counter?.services ?? []) {
    add(`${s.name} (SAC ${s.sacCode})`);
    two(`  ${formatQty(s.qty)} x ${money(s.rate)}`, money(s.lineTotal));
  }
  rule();
  if (show("TAX_SUMMARY") && !inv.billOfSupply) {
    for (const r of view.taxSummary ?? []) {
      two(`GST ${r.gstRate}% on ${money(r.taxable)}`, "");
      const igst = /[1-9]/.test(r.igst ?? "");
      if (igst) two("  IGST", money(r.igst));
      else {
        two("  CGST", money(r.cgst));
        two("  SGST", money(r.sgst));
      }
    }
    rule();
  }
  two("Sub total", money(t?.gross));
  if (/[1-9]/.test(t?.discount ?? "")) two("Discount", money(t?.discount));
  if (!inv.billOfSupply) {
    two("Taxable value", money(t?.taxable));
    two("GST", money(t?.tax));
  }
  if (/[1-9]/.test(t?.roundOff ?? "")) two("Round off", money(t?.roundOff));
  two("TOTAL Rs", money(t?.net), true);
  if (/[1-9]/.test(options.changeDue ?? "")) two("Change given", money(options.changeDue));
  add(amountInWords(t?.net));
  if (view.einvoice?.irn) add(`IRN ${view.einvoice.irn}`);
  rule();
  if (show("TERMS")) add(view.design?.terms || view.wording?.terms);
  if (show("DECLARATION")) add(view.wording?.declaration);
  if (show("PHARMACIST") && inv.pharmacistName) add(`Pharmacist ${inv.pharmacistName}${inv.pharmacistRegNo ? ` Reg. ${inv.pharmacistRegNo}` : ""}`);
  add("E. & O.E.");
  if (show("VERIFY_QR") && options.token && options.verifyOrigin && !view.practice) add(`Verify: ${options.verifyOrigin}${verifyPath(options.token)}`);
  return out;
}

export const receiptText = (lines: ReceiptLine[]): string => lines.map((l) => l.text).join("\n");
