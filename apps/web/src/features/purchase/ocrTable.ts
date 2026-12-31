import { renderPdfPages, rowsFromItems, tableFromRows, type TextItem } from "./pdfTable";

/**
 * Reading a photo or a scanned PDF of a distributor's bill in the browser (PUR-16): the Tesseract engine runs here from
 * files our own server hands out (public/ocr), so the bill never leaves the computer. Its words, with their positions,
 * go through the same row and table steps as a PDF's text, and the person confirms every column in the wizard.
 * The engine is slow on a phone and wrong on a crumpled bill, which is why nothing it reads is trusted unchecked.
 */

type Word = { text: string; bbox: { x0: number; y0: number; x1: number; y1: number } };
type Block = { paragraphs?: { lines?: { words?: Word[] }[] }[] };

/** Words in reading order from the engine's block tree. */
export function wordsOf(blocks: readonly Block[] | null | undefined): Word[] {
  return (blocks ?? []).flatMap((b) => (b.paragraphs ?? []).flatMap((p) => (p.lines ?? []).flatMap((l) => l.words ?? [])));
}

/** Rows of cells from OCR words: y grows downward in a picture, so it is flipped to match a PDF page. */
export function rowsFromWords(words: readonly Word[]): string[][] {
  const items: TextItem[] = words.map((w) => ({ str: w.text, x: w.bbox.x0, y: -w.bbox.y0, width: w.bbox.x1 - w.bbox.x0 }));
  const heights = words.map((w) => w.bbox.y1 - w.bbox.y0).sort((a, b) => a - b);
  const tolerance = Math.max(3, (heights[Math.floor(heights.length / 2)] ?? 10) * 0.6);
  return rowsFromItems(items, tolerance);
}

/** Reads one or more pictures (a photo, or the pages of a scanned PDF). Throws "NO_TEXT" or "NO_TABLE" like the PDF reader. */
export async function readImagesTable(images: readonly (File | Blob)[]): Promise<string[][]> {
  const { createWorker } = await import("tesseract.js");
  // The worker is loaded from our own address, not from a blob, which a strict security policy refuses.
  const worker = await createWorker("eng", 1, { workerPath: "/ocr/worker.min.js", corePath: "/ocr", langPath: "/ocr", gzip: true, workerBlobURL: false });
  try {
    const rows: string[][] = [];
    for (const image of images) {
      const { data } = await worker.recognize(image, {}, { blocks: true });
      rows.push(...rowsFromWords(wordsOf(data.blocks as Block[] | null)));
    }
    if (rows.length === 0) throw new Error("NO_TEXT");
    const table = tableFromRows(rows);
    if (!table) throw new Error("NO_TABLE");
    return table;
  } finally {
    await worker.terminate();
  }
}

export async function readScannedPdfTable(file: File): Promise<string[][]> {
  return readImagesTable(await renderPdfPages(file));
}
