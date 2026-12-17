/**
 * Telling a barcode scan from typing (POS_KEYBOARD.md): a scanner is a keyboard that sends the whole code in a few
 * milliseconds and ends with Enter. Pure, so it can be tested without a browser.
 */

/** Longest wait between two keystrokes of one scan, in ms (a person never types this fast), and the shortest code. */
export const SCAN_MAX_GAP_MS = 50;
export const SCAN_MIN_LENGTH = 4;

/**
 * Whether the keystrokes at {@code times} (ms, one per character, in order) were a scan: at least {@code minLength}
 * characters and no gap longer than {@code maxGapMs}.
 */
export function isScan(times: readonly number[], opts: { maxGapMs?: number; minLength?: number } = {}): boolean {
  const { maxGapMs = SCAN_MAX_GAP_MS, minLength = SCAN_MIN_LENGTH } = opts;
  if (times.length < minLength) return false;
  for (let i = 1; i < times.length; i += 1) {
    if (times[i]! - times[i - 1]! > maxGapMs) return false;
  }
  return true;
}

/** A scanned code as text: surrounding spaces and control characters (some scanners add a tab) are removed. */
export function cleanCode(raw: string): string {
  // eslint-disable-next-line no-control-regex
  return raw.replace(/[\u0000-\u001f\u007f]/g, "").trim();
}
