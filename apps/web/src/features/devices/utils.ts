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

/** Stale-save answer (409): someone else saved first, so the person reloads. */
export const STALE_MESSAGE = "Someone else changed this just now. Reload to see the latest, then try again.";

/** Business errors that belong to one field of the printer profile form (marunthagam-api error codes). */
export const PROFILE_CODE_FIELDS = {
  SYNC_DEVICE_BRANCH_INVALID: "branchId",
  SYNC_PRINTER_PROFILE_NAME_TAKEN: "name",
  SYNC_PRINTER_PAPER_SIZE_INVALID: "paperSize",
  SYNC_PRINTER_COPIES_INVALID: "copies",
  SYNC_PRINTER_PROFILE_IN_USE: "active",
} as const;

/** Business errors that belong to one field of the counter form. */
export const COUNTER_CODE_FIELDS = {
  SYNC_DEVICE_BRANCH_INVALID: "branchId",
  SYNC_COUNTER_NAME_TAKEN: "name",
  SYNC_PRINTER_PROFILE_INVALID: "printerProfileId",
  SYNC_COUNTER_PRINTER_INACTIVE: "printerProfileId",
  SYNC_COUNTER_IN_USE: "active",
} as const;

/** "Thermal 3 inch · 2 copies · cuts the paper" for a profile row. */
export function describeProfile(p: { paperSizeLabel?: string; copies?: number; autoCut?: boolean }): string {
  const copies = p.copies ?? 1;
  return [p.paperSizeLabel ?? "", `${copies} ${copies === 1 ? "copy" : "copies"}`, p.autoCut ? "auto cut" : ""].filter(Boolean).join(" · ");
}
