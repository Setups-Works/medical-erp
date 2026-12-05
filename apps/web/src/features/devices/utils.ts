/**
 * Barcode scan test (AUT-11). A USB / Bluetooth scanner works like a very fast keyboard: it types the code and presses
 * Enter. The test tells a scan from a person typing by speed and the final Enter. The limits are technical, not
 * business rules: a scanner sends a character every few milliseconds, a person takes well over 100 ms.
 */
export const SCAN_MIN_LENGTH = 6;
/** A scan averages under this many ms between characters; typing by hand is far slower. */
export const SCAN_MAX_AVG_GAP_MS = 50;

export type ScanVerdict = { ok: true; code: string } | { ok: false; reason: "TOO_SHORT" | "TOO_SLOW" | "NO_ENTER" };

/** `times` are the performance.now() of each character; `endedWithEnter` is whether Enter closed the input. */
export function judgeScan(code: string, times: readonly number[], endedWithEnter: boolean): ScanVerdict {
  const value = code.trim();
  if (value.length < SCAN_MIN_LENGTH) return { ok: false, reason: "TOO_SHORT" };
  if (!endedWithEnter) return { ok: false, reason: "NO_ENTER" };
  if (times.length < 2) return { ok: false, reason: "TOO_SLOW" };
  const avg = (times[times.length - 1]! - times[0]!) / (times.length - 1);
  return avg <= SCAN_MAX_AVG_GAP_MS ? { ok: true, code: value } : { ok: false, reason: "TOO_SLOW" };
}

export const SCAN_HELP: Record<"TOO_SHORT" | "TOO_SLOW" | "NO_ENTER", string> = {
  TOO_SHORT: "That was too short for a barcode. Scan a real barcode on a medicine strip or box.",
  TOO_SLOW: "That looks typed by hand, not scanned. Point the scanner at a barcode and pull the trigger.",
  NO_ENTER: "The scanner didn't press Enter after the code. Check its settings for a suffix of Enter (carriage return).",
};

export type CheckResult = "idle" | "pass" | "fail";
