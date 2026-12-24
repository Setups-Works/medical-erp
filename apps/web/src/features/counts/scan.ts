/**
 * Camera and hardware-scanner reading for a stock count (MOB-05). Pure: what a scanned text means, which count row it
 * belongs to and what the row's counted quantity becomes. A pack's GS1 DataMatrix or QR carries the GTIN (01), expiry
 * (17) and batch (10), which picks the batch; a plain EAN only picks the medicine.
 */
import { d } from "@marunthagam/billing-engine";

export type Scanned = {
  /** Codes to look up, best first. */
  codes: string[];
  batchNo?: string;
  /** yyyy-MM, from GS1 (17). */
  expiryMonth?: string;
};

const GS = String.fromCharCode(29);
/** Application identifiers read here: fixed length, or 0 for "up to the next separator". */
const AI: Record<string, number> = { "01": 14, "11": 6, "17": 6, "10": 0, "21": 0 };

function elements(text: string): Record<string, string> | null {
  const out: Record<string, string> = {};
  if (text.startsWith("(")) {
    for (const m of text.matchAll(/\((\d{2})\)([^(]*)/g)) out[m[1] ?? ""] = (m[2] ?? "").split(GS).join("");
    return out;
  }
  let rest = text;
  while (rest) {
    if (rest.startsWith(GS)) {
      rest = rest.slice(1);
      continue;
    }
    const id = rest.slice(0, 2);
    const length = AI[id];
    if (length === undefined) break;
    const end = length || (rest.indexOf(GS) === -1 ? rest.length : rest.indexOf(GS)) - 2;
    out[id] = rest.slice(2, 2 + end);
    rest = rest.slice(2 + end);
  }
  return out;
}

export function parseScan(raw: string): Scanned | null {
  // Scanners may prefix a symbology identifier such as ]d2 or ]C1.
  const text = raw.trim().replace(/^\][A-Za-z]\d/, "");
  if (!text) return null;
  const gs1 = text.startsWith(GS) || /^\(?01\)?\d{14}/.test(text) ? elements(text.replace(new RegExp(`^${GS}+`), "")) : null;
  const gtin = gs1?.["01"];
  if (!gs1 || !gtin || !/^\d{14}$/.test(gtin)) return { codes: [text] };
  // The same product is often saved as the 13 or 12 digit code printed beside the square.
  const codes = [gtin];
  if (gtin.startsWith("0")) codes.push(gtin.slice(1));
  if (gtin.startsWith("00")) codes.push(gtin.slice(2));
  const expiry = gs1["17"];
  return {
    codes,
    batchNo: gs1["10"] || undefined,
    expiryMonth: expiry && /^\d{6}$/.test(expiry) ? `20${expiry.slice(0, 2)}-${expiry.slice(2, 4)}` : undefined,
  };
}

export type ScanLine = { id?: string; itemId?: string; batchNo?: string; expiry?: string };

const tidy = (batch: string) => batch.replace(/\s+/g, "").toUpperCase();

/**
 * The count rows a scan of this medicine can mean. A batch printed in the code narrows to that batch only (none means the
 * batch isn't on this count, never "some other batch"); the expiry month then separates two rows of the same batch number.
 */
export function matchLines<T extends ScanLine>(lines: readonly T[], itemId: string, scanned: Scanned): T[] {
  let found = lines.filter((l) => l.itemId === itemId);
  if (scanned.batchNo) {
    const batch = tidy(scanned.batchNo);
    found = found.filter((l) => tidy(l.batchNo ?? "") === batch);
    const sameMonth = found.filter((l) => scanned.expiryMonth && l.expiry?.startsWith(scanned.expiryMonth));
    if (sameMonth.length > 0) found = sameMonth;
  }
  return found;
}

/** One more on the row. A blank or unreadable box counts as nothing counted yet. */
export function addOne(current: string | undefined): string {
  const text = (current ?? "").trim();
  return d(/^\d+(\.\d+)?$/.test(text) ? text : "0").plus(1).toString();
}

/**
 * A camera sees the same label many times a second. A code counts when it first appears, and again only after it has been
 * out of view for `gapMs`.
 */
export function createScanGate(gapMs = 1500) {
  const seen = new Map<string, number>();
  return (code: string, now: number): boolean => {
    const last = seen.get(code);
    seen.set(code, now);
    return last === undefined || now - last > gapMs;
  };
}
