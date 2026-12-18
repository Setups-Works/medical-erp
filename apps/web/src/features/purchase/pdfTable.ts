/**
 * Turning the text of a distributor's PDF bill into the same rows a CSV gives (PUR-16). Pure: only the text and where it
 * sits on the page are used. The person still confirms every column and every medicine in the import wizard, so a
 * wrong guess here shows up as a column to fix, never as a wrong bill.
 */

export type TextItem = { str: string; x: number; y: number; width: number };

/** Rows of cells from positioned text: items on one line (same y within a tolerance) read left to right; a gap wider than a few characters starts a new cell. */
export function rowsFromItems(items: readonly TextItem[], lineTolerance = 3, gapChars = 1.6): string[][] {
  const used = items.filter((i) => i.str.trim() !== "");
  const lines: TextItem[][] = [];
  for (const item of [...used].sort((a, b) => b.y - a.y || a.x - b.x)) {
    const line = lines.find((l) => Math.abs(l[0]!.y - item.y) <= lineTolerance);
    if (line) line.push(item);
    else lines.push([item]);
  }
  return lines.map((line) => {
    const sorted = [...line].sort((a, b) => a.x - b.x);
    const cells: string[] = [];
    let end = Number.NEGATIVE_INFINITY;
    for (const it of sorted) {
      const charWidth = it.str.length > 0 ? it.width / it.str.length : 0;
      if (cells.length > 0 && it.x - end <= gapChars * charWidth) cells[cells.length - 1] += ` ${it.str.trim()}`;
      else cells.push(it.str.trim());
      end = it.x + it.width;
    }
    return cells;
  });
}

const normal = (s: string) => s.toLowerCase().replace(/[^a-z0-9]/g, "");

/** Words a bill's column headings usually hold; a row with three of them is taken as the heading. */
const HEADING_WORDS = ["item", "product", "description", "batch", "exp", "expiry", "qty", "quantity", "free", "rate", "ptr", "mrp", "disc", "discount", "code", "hsn", "amount", "mfg", "pack"];

/** The heading row and the item rows under it; rows with far fewer cells than the heading (totals, addresses, footers) are left out. */
export function tableFromRows(rows: readonly string[][]): string[][] | null {
  const at = rows.findIndex((r) => r.filter((c) => HEADING_WORDS.some((w) => normal(c).includes(w))).length >= 3);
  if (at < 0) return null;
  const head = rows[at]!;
  const body = rows.slice(at + 1).filter((r) => r.length >= Math.max(3, Math.ceil(head.length * 0.6)) && r.length <= head.length + 2);
  if (body.length === 0) return null;
  // One name per column, even when the bill repeats a heading.
  const seen = new Map<string, number>();
  const named = head.map((h) => {
    const n = (seen.get(h) ?? 0) + 1;
    seen.set(h, n);
    return n === 1 ? h : `${h} (${n})`;
  });
  return [named, ...body.map((r) => [...r, ...Array.from({ length: Math.max(0, head.length - r.length) }, () => "")])];
}

async function openPdf(file: File) {
  const pdfjs = await import("pdfjs-dist");
  pdfjs.GlobalWorkerOptions.workerSrc = new URL("pdfjs-dist/build/pdf.worker.min.mjs", import.meta.url).toString();
  return pdfjs.getDocument({ data: new Uint8Array(await file.arrayBuffer()) }).promise;
}

/** Each page of a PDF drawn to a picture (twice the page size, for the OCR), for a PDF that is only a scan. */
export async function renderPdfPages(file: File): Promise<Blob[]> {
  const doc = await openPdf(file);
  const pages: Blob[] = [];
  for (let n = 1; n <= doc.numPages; n += 1) {
    const page = await doc.getPage(n);
    const viewport = page.getViewport({ scale: 2 });
    const canvas = document.createElement("canvas");
    canvas.width = Math.ceil(viewport.width);
    canvas.height = Math.ceil(viewport.height);
    await page.render({ canvas, viewport }).promise;
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/png"));
    if (blob) pages.push(blob);
  }
  return pages;
}

/** Reads a PDF's text layer in the browser. Throws a message for a PDF with no text (a scan) or no recognisable table. */
export async function readPdfTable(file: File): Promise<string[][]> {
  const doc = await openPdf(file);
  const rows: string[][] = [];
  for (let n = 1; n <= doc.numPages; n += 1) {
    const content = await (await doc.getPage(n)).getTextContent();
    const items: TextItem[] = [];
    for (const it of content.items) {
      if ("str" in it) items.push({ str: it.str, x: it.transform[4] ?? 0, y: it.transform[5] ?? 0, width: it.width });
    }
    rows.push(...rowsFromItems(items));
  }
  if (rows.length === 0) throw new Error("NO_TEXT");
  const table = tableFromRows(rows);
  if (!table) throw new Error("NO_TABLE");
  return table;
}
