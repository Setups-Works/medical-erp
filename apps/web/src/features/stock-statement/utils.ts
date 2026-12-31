import type { StockStatementRow } from "@marunthagam/api-client";

export const STATEMENT_VIEW = "inventory.statement.view";
export const STATEMENT_SEND = "inventory.statement.send";
export const NO_COMPANY = "No company";
export const MONTHS_BACK = 24;

/** The honest note of what the statement is and is not. */
export const STATEMENT_NOTE =
  "Quantities in units, replayed from the stock ledger. Sales leave out the free units, which are in Free. Other movements are adjustments, counts, transfers, vouchers and opening stock, so Closing is always the ledger's stock at the end of the month. The file is CSV, which Excel opens; print the page for a PDF.";

const NAMES = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];

/** "2026-11" → "November 2026". */
export function monthLabel(month: string): string {
  const [y, m] = month.split("-");
  const name = NAMES[Number(m) - 1];
  return name && y ? `${name} ${y}` : month;
}

/** This month and the ones before it, newest first (yyyy-MM), from the business's current month. */
export function monthOptions(currentMonth: string, count = MONTHS_BACK): { value: string; label: string }[] {
  const [y, m] = currentMonth.split("-").map(Number);
  if (!y || !m) return [];
  const out: { value: string; label: string }[] = [];
  for (let i = 0; i < count; i++) {
    const index = y * 12 + (m - 1) - i;
    const value = `${Math.floor(index / 12)}-${String((index % 12) + 1).padStart(2, "0")}`;
    out.push({ value, label: monthLabel(value) });
  }
  return out;
}

export type CompanyGroup = { key: string; name: string; rows: StockStatementRow[] };

/** The page's rows under their company, in the order the API sent them (companies by name, those without one last). */
export function groupByCompany(rows: StockStatementRow[]): CompanyGroup[] {
  const groups: CompanyGroup[] = [];
  for (const r of rows) {
    const key = r.manufacturerId ?? "none";
    const last = groups[groups.length - 1];
    if (last && last.key === key) last.rows.push(r);
    else groups.push({ key, name: r.manufacturerName ?? NO_COMPANY, rows: [r] });
  }
  return groups;
}

/** A quantity shown without trailing zeros: "100.0000" → "100", "2.5000" → "2.5", "-1.0000" → "-1". Text only, never a float. */
export function qty(value: string | undefined): string {
  if (!value) return "0";
  const t = value.includes(".") ? value.replace(/0+$/, "").replace(/\.$/, "") : value;
  return t === "-0" || t === "" ? "0" : t;
}

export const isSearchTooShort = (text: string) => text.trim().length > 0 && text.trim().length < 2;
