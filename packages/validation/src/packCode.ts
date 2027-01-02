/**
 * What a scanned or typed pack code means (MOB-05, MF-06), for the web and the phone app. A pack's GS1 DataMatrix or QR carries
 * the GTIN (01), expiry (17) and batch (10), which picks the batch; a plain EAN only picks the medicine.
 */
export type Scanned = {
  /** Codes to look up, best first. */
  codes: string[];
  batchNo?: string;
  /** yyyy-MM, from GS1 (17). */
  expiryMonth?: string;
};

const GS = String.fromCharCode(29);
/** Application identifiers with a fixed length. Every other one runs up to the next separator. */
const FIXED: Record<string, number> = { "00": 18, "01": 14, "02": 14, "11": 6, "12": 6, "13": 6, "15": 6, "16": 6, "17": 6, "20": 2 };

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
    const end = FIXED[id] ?? (rest.indexOf(GS) === -1 ? rest.length : rest.indexOf(GS)) - 2;
    out[id] = rest.slice(2, 2 + end);
    rest = rest.slice(2 + end);
  }
  return out;
}

/** A GS1 Digital Link: a web address that carries the same numbers, such as https://id.gs1.org/01/08901234567894/10/B12?17=280731. */
function digitalLink(text: string): Record<string, string> | null {
  const link = /^https?:\/\/[^?#]*?\/01\/(\d{14})(?=[/?#]|$)([^?#]*)(?:\?([^#]*))?/i.exec(text);
  if (!link) return null;
  const out: Record<string, string> = { "01": link[1]! };
  const read = (value: string) => {
    try {
      return decodeURIComponent(value);
    } catch {
      return value;
    }
  };
  for (const m of (link[2] ?? "").matchAll(/\/(\d{2})\/([^/]+)/g)) out[m[1]!] = read(m[2]!);
  for (const m of (link[3] ?? "").matchAll(/(?:^|&)(\d{2})=([^&]*)/g)) out[m[1]!] = read(m[2]!);
  return out;
}

export function parseScan(raw: string): Scanned | null {
  // Scanners may prefix a symbology identifier such as ]d2 or ]C1.
  const text = raw.trim().replace(/^\][A-Za-z]\d/, "");
  if (!text) return null;
  const gs1 = digitalLink(text) ?? (text.startsWith(GS) || /^\(?01\)?\d{14}/.test(text) ? elements(text.replace(new RegExp(`^${GS}+`), "")) : null);
  const gtin = gs1?.["01"];
  if (!gs1 || !gtin || !/^\d{14}$/.test(gtin)) return { codes: /^0\d{12}$/.test(text) ? [text, text.slice(1)] : [text] }; // An iPhone reads a 12 digit UPC as 13 digits with a 0 before it.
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
