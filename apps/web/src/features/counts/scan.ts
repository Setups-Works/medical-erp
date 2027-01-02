/** Scanning for a stock count (MOB-05). What a code means is shared with the phone app: `packCode.ts` in `@marunthagam/validation`. */
import { d } from "@marunthagam/billing-engine";

export { createScanGate, matchLines, parseScan, type ScanLine, type Scanned } from "@marunthagam/validation";

/** One more on the row. A blank or unreadable box counts as nothing counted yet. */
export function addOne(current: string | undefined): string {
  const text = (current ?? "").trim();
  return d(/^\d+(\.\d+)?$/.test(text) ? text : "0").plus(1).toString();
}
