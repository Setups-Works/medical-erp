/**
 * Barcode symbols for labels (INV-15), pure and dependency-free so they can be tested without a browser. A symbol is a
 * string of modules: "1" is a bar, "0" a space, one character per module width.
 *
 * - EAN-13: only for exactly 13 digits whose GS1 check digit is right ({@link isEan13}).
 * - Code 128 (set B, printable ASCII): everything else, such as supplier codes with letters.
 * QR labels are drawn by the web app (features/catalog/labelRaster.ts).
 */

/** Code 128 bar / space widths for values 0 to 105 (start codes 103 to 105 included), then the stop pattern (7 widths). */
const CODE128_WIDTHS = [
  "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
  "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
  "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
  "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
  "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
  "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
  "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
  "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
  "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
  "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
  "114131", "311141", "411131", "211412", "211214", "211232",
] as const;
const CODE128_STOP = "2331112";
const START_B = 104;

/** Printable ASCII (space to ~): what Code 128 set B can carry. */
export const CODE128_PATTERN = /^[\x20-\x7e]+$/;

/** The values a Code 128 B symbol carries: start, one per character, check, stop is added by the encoder. */
export function code128Values(text: string): number[] {
  if (!CODE128_PATTERN.test(text)) throw new Error("Code 128 B carries printable ASCII only.");
  const data = Array.from(text, (c) => c.charCodeAt(0) - 32);
  let sum = START_B;
  data.forEach((v, i) => {
    sum += v * (i + 1);
  });
  return [START_B, ...data, sum % 103];
}

function runs(widths: string): string {
  let out = "";
  let bar = true;
  for (const w of widths) {
    out += (bar ? "1" : "0").repeat(Number(w));
    bar = !bar;
  }
  return out;
}

/** Code 128 set B as modules (the quiet zone is added by the drawing). */
export function encodeCode128(text: string): string {
  return code128Values(text).map((v) => runs(CODE128_WIDTHS[v]!)).join("") + runs(CODE128_STOP);
}

const L = ["0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011"] as const;
const G = ["0100111", "0110011", "0011011", "0100001", "0011101", "0111001", "0000101", "0010001", "0001001", "0010111"] as const;
const R = L.map((p) => p.replace(/[01]/g, (b) => (b === "1" ? "0" : "1")));
/** Which of the six left digits use the G set, from the first digit. */
const PARITY = ["LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL"] as const;

/** GS1 check digit of a payload: digits weighted 3, 1, 3, 1 … from the right. */
function checkDigit(payload: string): number {
  let sum = 0;
  for (let i = 0; i < payload.length; i += 1) sum += Number(payload[payload.length - 1 - i]) * (i % 2 === 0 ? 3 : 1);
  return (10 - (sum % 10)) % 10;
}

/** Exactly 13 digits with a right GS1 check digit: the only codes drawn as EAN-13. */
export function isEan13(code: string): boolean {
  return /^[0-9]{13}$/.test(code) && checkDigit(code.slice(0, 12)) === Number(code[12]);
}

/** EAN-13 as 95 modules: guards, six left digits (parity from the first digit), centre guard, six right digits. */
export function encodeEan13(code: string): string {
  if (!isEan13(code)) throw new Error("EAN-13 needs 13 digits with a right check digit.");
  const parity = PARITY[Number(code[0])]!;
  let out = "101";
  for (let i = 1; i <= 6; i += 1) out += (parity[i - 1] === "L" ? L : G)[Number(code[i])]!;
  out += "01010";
  for (let i = 7; i <= 12; i += 1) out += R[Number(code[i])]!;
  return out + "101";
}

export type BarcodeSymbol = { kind: "EAN13" | "CODE128"; modules: string };

/** The symbol to print for a code: EAN-13 for a valid 13-digit code, Code 128 for the rest; null when it can't be drawn. */
export function barcodeSymbol(code: string): BarcodeSymbol | null {
  if (isEan13(code)) return { kind: "EAN13", modules: encodeEan13(code) };
  if (code.length > 0 && CODE128_PATTERN.test(code)) return { kind: "CODE128", modules: encodeCode128(code) };
  return null;
}
