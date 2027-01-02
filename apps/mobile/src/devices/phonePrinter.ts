import { printAsync, type PrintOptions } from "expo-print";
import { type Printer, PrinterProblem, type Receipt } from "./printer";

const POINTS_PER_MM = 72 / 25.4;
const MARGIN_MM = 3;
const escape = (text: string) => text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");

/** The same lines as on the receipt printer, as wide as the roll. A letter of a typewriter font is 0.6 of its height wide; an iPhone draws the page some 7% larger. */
export function receiptPage({ lines, columns }: Receipt) {
  const width = columns <= 32 ? 58 : 80;
  const letter = (width - 2 * MARGIN_MM) / columns / 0.68;
  const line = letter * 1.3;
  // Two lines to spare: one hair too low would push an empty second page out of the printer.
  const height = Math.ceil((lines.length + 2) * line + 2 * MARGIN_MM);
  const size = (mm: number) => `${mm.toFixed(2)}mm`; // design-ok: paper, not an amount
  const rows = lines.map((l) => `<p${l.center ? ' class="c"' : ""}>${l.bold ? `<b>${escape(l.text)}</b>` : escape(l.text)}</p>`).join("");
  const html = `<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><style>@page{size:${size(width)} ${size(height)};margin:0}body{margin:${size(MARGIN_MM)};font:${size(letter)}/${size(line)} "Courier New",monospace;-webkit-text-size-adjust:none}p{margin:0;min-height:${size(line)};white-space:pre}.c{text-align:center}</style></head><body>${rows}</body></html>`;
  return { html, width: Math.round(width * POINTS_PER_MM), height: Math.round(height * POINTS_PER_MM) };
}

/** The phone's print dialog: any printer the phone knows, or a PDF. False when the person closed it (an iPhone says so, Android doesn't). */
export async function printDialog(options: PrintOptions): Promise<boolean> {
  try {
    await printAsync(options);
    return true;
  } catch (e) {
    if ((e as { code?: string }).code === "ERR_PRINT_INCOMPLETE") return false;
    throw new PrinterProblem("Couldn't open the phone's print dialog. Share the PDF instead.");
  }
}

/** Works everywhere, Expo Go too. */
export const phonePrinter = (): Printer => ({
  name: "this phone",
  open: async () => undefined,
  print: (receipt) => printDialog(receiptPage(receipt)),
  close: async () => undefined,
});
