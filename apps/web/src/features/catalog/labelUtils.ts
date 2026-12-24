import { barcodeSymbol, formatDate, formatMoney } from "@marunthagam/ui";

/** How many labels the preview draws; the print job has all of them. A screen limit, not a business rule. */
export const PREVIEW_LABELS = 6;
/** The preview is drawn this much bigger than the real label so the text can be read. */
export const PREVIEW_SCALE = 2.2;

/** What one label says. Empty parts are left off. */
export type LabelData = { name: string; pack: string; batchNo: string; expiry: string; mrp: string; code: string };

/** The label's words from the medicine, the chosen batch (if any) and the barcode. Dates and money use the app's formats. */
export function labelData(args: { name: string; pack: string; code: string; batch?: { batchNo?: string; expiryDate?: string; mrp?: string } | null }): LabelData {
  const b = args.batch;
  return {
    name: args.name,
    pack: args.pack,
    batchNo: b?.batchNo ?? "",
    expiry: b?.expiryDate ? formatDate(b.expiryDate) : "",
    mrp: b?.mrp ? formatMoney(b.mrp) : "",
    code: args.code,
  };
}

/** The symbol a code is drawn as, in words for the screen. */
export function symbolNote(code: string): string {
  const s = barcodeSymbol(code);
  if (!s) return "This code can't be drawn as a barcode.";
  return s.kind === "EAN13" ? "Drawn as EAN-13." : "Drawn as Code 128 (EAN-13 is used only for a valid 13-digit code).";
}

/** Fields that need a batch and so stay empty until one is chosen. */
export const BATCH_FIELDS: readonly string[] = ["BATCH", "EXPIRY", "MRP"];

/** "50 x 25 mm" from the API's strings, or null if they are not positive numbers. */
export function sizeMm(size: { widthMm?: string; heightMm?: string } | undefined): { w: number; h: number } | null {
  const w = Number(size?.widthMm);
  const h = Number(size?.heightMm);
  return Number.isFinite(w) && Number.isFinite(h) && w > 0 && h > 0 ? { w, h } : null;
}
