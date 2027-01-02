/** Bill reprint (/sales/invoices/[id]/print, POS-10 / POS-25 / POS-27): the paper sizes, the QR link and the amount in words. */

export { amountInWords, billTitle, isThermal, verifyPath } from "@marunthagam/ui/receipt";

export const PRINT_PERMISSION = "sales.invoice.print";

/** PAGES.md route /sales/invoices/[id]/print; served as /sales/invoices/print?id= (static export, ADR-0003). */
export const printHref = (id: string): string => `/sales/invoices/print/?id=${encodeURIComponent(id)}`;

/** Roll widths print as one tall page; A4 / A5 as sheets. The names match the @page rules in globals.css. */
export const PAPER_PAGE: Record<string, string> = { THERMAL_2: "thermal2", THERMAL_3: "thermal3", A4: "a4", A5: "a5" };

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
