import { gstr2bLine } from "@marunthagam/validation";
import type { Gstr2bLine } from "@marunthagam/api-client";

type Raw = Record<string, unknown>;

const list = (v: unknown): Raw[] => (Array.isArray(v) ? (v as Raw[]) : []);
const text = (v: unknown): string => (typeof v === "string" || typeof v === "number" ? String(v) : "");
/** Paise as a whole number, so amounts are never added as floating point. */
const paise = (v: unknown): bigint => {
  const m = /^(-?)(\d+)(?:\.(\d{1,2}))?$/.exec(text(v) || "0");
  if (!m) throw new Error("amount");
  const value = BigInt(m[2] ?? "0") * BigInt(100) + BigInt((m[3] ?? "").padEnd(2, "0"));
  return m[1] ? -value : value;
};
const rupees = (v: bigint): string => {
  const digits = (v < BigInt(0) ? -v : v).toString().padStart(3, "0");
  return `${v < BigInt(0) ? "-" : ""}${digits.slice(0, -2)}.${digits.slice(-2)}`;
};
const sum = (rows: Raw[], keys: string[]): string => rupees(rows.reduce((total, row) => keys.reduce((t, key) => t + paise(row[key]), total), BigInt(0)));

/** GSTR-2B dates are dd-mm-yyyy. */
const isoDate = (v: string): string | undefined => {
  const m = /^(\d{2})-(\d{2})-(\d{4})$/.exec(v);
  return m ? `${m[3]}-${m[2]}-${m[1]}` : undefined;
};

/** Reads the B2B invoices out of the portal's GSTR-2B JSON. Returns null when the file is something else. */
export function parse2b(source: string): Gstr2bLine[] | null {
  try {
    const root = JSON.parse(source) as { data?: { docdata?: { b2b?: unknown } } };
    const suppliers = list(root.data?.docdata?.b2b);
    const lines = suppliers.flatMap((s) =>
      list(s.inv).map((invoice) => {
        const items = list(invoice.items).length ? list(invoice.items) : [invoice];
        return gstr2bLine.parse({
          gstin: text(s.ctin),
          name: text(s.trdnm) || undefined,
          invoiceNo: text(invoice.inum),
          invoiceDate: isoDate(text(invoice.dt)),
          taxable: sum(items, ["txval"]),
          tax: sum(items, ["igst", "cgst", "sgst"]),
        });
      }),
    );
    return lines.length ? lines : null;
  } catch {
    return null;
  }
}
