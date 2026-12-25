/** Bill reprint (/sales/invoices/[id]/print, POS-10 / POS-25 / POS-27): the paper sizes, the QR link and the amount in words. */

import type { SalesPrintView } from "@marunthagam/api-client";

export const PRINT_PERMISSION = "sales.invoice.print";

/** PAGES.md route /sales/invoices/[id]/print; served as /sales/invoices/print?id= (static export, ADR-0003). */
export const printHref = (id: string): string => `/sales/invoices/print/?id=${encodeURIComponent(id)}`;

/** The public page behind the printed QR. The token is the only key and is not personal data. */
export const verifyPath = (token: string): string => `/invoice-check/?token=${encodeURIComponent(token)}`;

/** Roll widths print as one tall page; A4 / A5 as sheets. The names match the @page rules in globals.css. */
export const PAPER_PAGE: Record<string, string> = { THERMAL_2: "thermal2", THERMAL_3: "thermal3", A4: "a4", A5: "a5" };
export const isThermal = (template: string): boolean => template === "THERMAL_2" || template === "THERMAL_3";

const ONES = ["", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen"];
const TENS = ["", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"];

function below1000(n: number): string {
  const parts: string[] = [];
  if (n >= 100) parts.push(`${ONES[Math.floor(n / 100)]} Hundred`);
  const rest = n % 100;
  if (rest > 0) parts.push(rest < 20 ? ONES[rest]! : `${TENS[Math.floor(rest / 10)]}${rest % 10 ? ` ${ONES[rest % 10]}` : ""}`);
  return parts.join(" ");
}

/** Indian grouping (crore, lakh, thousand) of a whole number given as digits, so no money ever goes through a JS number. */
function wholeInWords(digits: string): string {
  let n = BigInt(digits);
  if (n === 0n) return "Zero";
  const crore = n / 10000000n;
  n %= 10000000n;
  const out: string[] = [];
  if (crore > 0n) out.push(`${crore >= 100n ? wholeInWords(crore.toString()) : below1000(Number(crore))} Crore`);
  const lakh = Number(n / 100000n);
  n %= 100000n;
  if (lakh > 0) out.push(`${below1000(lakh)} Lakh`);
  const thousand = Number(n / 1000n);
  n %= 1000n;
  if (thousand > 0) out.push(`${below1000(thousand)} Thousand`);
  if (n > 0n) out.push(below1000(Number(n)));
  return out.join(" ");
}

/** What the bill is called. A firm that may not collect GST prints a bill of supply under the composition scheme, and a plain invoice when it has no GSTIN. */
export function billTitle(view: Pick<SalesPrintView, "practice" | "invoice" | "letterhead">): string {
  if (view.practice) return "PRACTICE - NOT A TAX INVOICE";
  if (!view.invoice?.billOfSupply) return "TAX INVOICE";
  return view.invoice.compositionScheme || view.letterhead?.gstin ? "BILL OF SUPPLY" : "INVOICE";
}

/**
 * The grand total in words for the bill ("Rupees One Hundred Eighteen Only"), from the API's decimal text. Paise are
 * read from the first two decimals. Anything that isn't a plain non-negative decimal gives an empty string.
 */
export function amountInWords(amount: string | undefined | null): string {
  const m = /^(\d{1,15})(?:\.(\d{1,4}))?$/.exec((amount ?? "").trim());
  if (!m) return "";
  const paise = Number(`${m[2] ?? ""}00`.slice(0, 2));
  const rupees = wholeInWords(m[1]!);
  return `Rupees ${rupees}${paise > 0 ? ` and ${below1000(paise)} Paise` : ""} Only`;
}

/** Expiry as the trade prints it: 2028-07-31 is 07/28. */
export const expiryMonth = (date: string | undefined | null): string => {
  const m = /^\d{2}(\d{2})-(\d{2})/.exec(date ?? "");
  return m ? `${m[2]}/${m[1]}` : "";
};

/** One A4 page of the wholesale invoice holds this many text rows of goods; a product name longer than one row takes more. */
export const TRADE_PAGE_ROWS = 19;
/** Printed widths in mm, with some room kept for words that move whole to the next row. Capitals and digits are the wide ones. */
const NAME_COLUMN_MM = 38;
const WIDE_LETTER_MM = 2;
const LETTER_MM = 1.45;
export function tradeRows(name: string | undefined | null): number {
  const width = [...(name ?? "")].reduce((sum, letter) => sum + (/[A-Z0-9]/.test(letter) ? WIDE_LETTER_MM : LETTER_MM), 0);
  return Math.max(1, Math.ceil(width / NAME_COLUMN_MM));
}

/** Shares the lines out over pages before drawing, so every page can say "Page 1 / 3". An invoice always has one page at least. */
export function tradePages<T extends { itemName?: string | null }>(lines: T[], pageRows: number = TRADE_PAGE_ROWS): { lines: T[]; free: number }[] {
  const pages: { lines: T[]; free: number }[] = [{ lines: [], free: pageRows }];
  for (const line of lines) {
    const rows = tradeRows(line.itemName);
    let page = pages[pages.length - 1]!;
    if (page.lines.length > 0 && rows > page.free) {
      page = { lines: [], free: pageRows };
      pages.push(page);
    }
    page.lines.push(line);
    page.free = Math.max(0, page.free - rows);
  }
  return pages;
}
