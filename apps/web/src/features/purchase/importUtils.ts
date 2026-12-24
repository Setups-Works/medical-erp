/**
 * Reading a distributor's CSV bill in the browser for the import mapping wizard (PUR-04, Hub #512). Pure: the file never
 * leaves the computer; only the chosen column names and item codes are saved. Amounts stay text: nothing is calculated.
 */

/** Comma separated text with "quoted, cells" and doubled quotes; empty lines are dropped. */
export function parseCsv(text: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let cell = "";
  let quoted = false;
  const src = text.replace(/^﻿/, "");
  for (let i = 0; i < src.length; i += 1) {
    const c = src[i]!;
    if (quoted) {
      if (c !== '"') cell += c;
      else if (src[i + 1] === '"') {
        cell += '"';
        i += 1;
      } else quoted = false;
    } else if (c === '"') quoted = true;
    else if (c === ",") {
      row.push(cell);
      cell = "";
    } else if (c === "\n" || c === "\r") {
      if (c === "\r" && src[i + 1] === "\n") i += 1;
      row.push(cell);
      rows.push(row);
      row = [];
      cell = "";
    } else cell += c;
  }
  if (cell !== "" || row.length > 0) rows.push([...row, cell]);
  return rows.map((r) => r.map((v) => v.trim())).filter((r) => r.some((v) => v !== ""));
}

const normal = (s: string) => s.toLowerCase().replace(/[^a-z0-9]/g, "");

/** Header names distributors commonly use, per field. Only a first guess: the person confirms every column. */
const ALIASES: Record<string, string[]> = {
  supplierCode: ["itemcode", "productcode", "code", "sku"],
  itemName: ["itemname", "productname", "product", "description", "item"],
  batchNo: ["batch", "batchno", "batchnumber", "lot"],
  expiry: ["expiry", "exp", "expdate", "expirydate"],
  qty: ["qty", "quantity", "billqty"],
  freeQty: ["free", "freeqty", "scheme", "freequantity"],
  rate: ["rate", "ptr", "price", "purchaserate"],
  mrp: ["mrp"],
  discountPct: ["disc", "discount", "discpct", "discountpercent"],
  packLabel: ["pack", "packing", "packsize"],
  manufacturer: ["mfg", "mfr", "maker", "company", "manufacturername"],
  scheme: ["offer", "deal", "free", "freescheme"],
  stockQty: ["stock", "qty", "quantity", "balance", "closingstock", "available"],
};

/** The saved column where the file still has it, else a guess by name; each header is used once. */
export function guessColumns(headers: readonly string[], saved: Record<string, string>, fields: readonly string[]): Record<string, string> {
  const out: Record<string, string> = {};
  const used = new Set<string>();
  const take = (field: string, header: string | undefined) => {
    if (header !== undefined && !used.has(header)) {
      out[field] = header;
      used.add(header);
    }
  };
  for (const f of fields) take(f, headers.find((h) => h === saved[f]));
  for (const f of fields) {
    if (out[f]) continue;
    const names = [normal(f), ...(ALIASES[f] ?? [])];
    take(f, headers.find((h) => !used.has(h) && names.includes(normal(h))));
  }
  return out;
}

export type BillLine = Record<string, string> & { rowNumber: string };

/** The rows as field → text, using the chosen columns. Row numbers are the file's lines (the header is row 1). */
export function mapRows(table: string[][], columns: Record<string, string>): BillLine[] {
  const [headers = [], ...rows] = table;
  const at = Object.entries(columns).map(([field, header]) => [field, headers.indexOf(header)] as const);
  return rows.map((cells, i) => {
    const line: BillLine = { rowNumber: String(i + 2) };
    for (const [field, index] of at) line[field] = index < 0 ? "" : (cells[index] ?? "");
    return line;
  });
}

/** How a supplier's code is matched: without regard to case or surrounding space, as the server does. */
export const codeKey = (code: string) => code.trim().toLowerCase();

const QUANTITY = /^\d{1,9}(\.\d{1,3})?$/;
const MONEY = /^\d{1,9}(\.\d{1,4})?$/;
const EXPIRY = /^(0?[1-9]|1[0-2])[/-](\d{2}|\d{4})$/;

/** What is wrong with a mapped line, in words; empty when it reads cleanly. */
export function lineProblems(line: BillLine): string[] {
  const out: string[] = [];
  if (!line.supplierCode) out.push("No item code");
  if (!line.batchNo) out.push("No batch number");
  if (!EXPIRY.test(line.expiry ?? "")) out.push("Expiry isn't MM/YY or MM/YYYY");
  if (!QUANTITY.test(line.qty ?? "") || /^0+(\.0+)?$/.test(line.qty ?? "")) out.push("Quantity isn't a number above 0");
  if (line.freeQty && !QUANTITY.test(line.freeQty)) out.push("Free quantity isn't a number");
  if (!MONEY.test(line.rate ?? "")) out.push("Rate isn't a number");
  if (!MONEY.test(line.mrp ?? "")) out.push("MRP isn't a number");
  return out;
}

/** MM/YY, MM/YYYY or MM-YYYY as the entry form wants it, MM/YYYY (a two-digit year is 20YY). */
export function entryExpiry(text: string): string {
  const m = EXPIRY.exec(text.trim());
  if (!m) return text.trim();
  const year = m[2]!.length === 2 ? `20${m[2]}` : m[2]!;
  return `${m[1]!.padStart(2, "0")}/${year}`;
}

/** One cleanly read, matched line as a purchase entry line; the review on the draft still checks it again. */
export function toEntryLine(line: BillLine, itemId: string) {
  const blank = (v: string | undefined) => (v && v.trim() !== "" ? v.trim() : undefined);
  return {
    itemId,
    batchNo: (line.batchNo ?? "").trim(),
    expiry: entryExpiry(line.expiry ?? ""),
    qty: (line.qty ?? "").trim(),
    freeQty: blank(line.freeQty),
    rate: (line.rate ?? "").trim(),
    mrp: (line.mrp ?? "").trim(),
    discountPct: blank(line.discountPct),
  };
}

/** A blank bill file with Marunthagam's own column names, for a distributor that can type its bill into a spreadsheet (INT-04). */
export function templateCsv(labels: readonly string[]): string {
  const cell = (v: string) => (/[",\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v);
  return `${labels.map(cell).join(",")}\n`;
}
