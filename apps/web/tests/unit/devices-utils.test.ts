import { describe, expect, it } from "vitest";
import { SCAN_MAX_AVG_GAP_MS, SCAN_MIN_LENGTH, judgeScan } from "@/features/devices/utils";

/** Timestamps of `n` characters, `gap` ms apart. */
const at = (n: number, gap: number) => Array.from({ length: n }, (_, i) => 1000 + i * gap);

describe("judgeScan", () => {
  it("passes a fast burst closed by Enter", () => {
    expect(judgeScan("8901234567890", at(13, 8), true)).toEqual({ ok: true, code: "8901234567890" });
  });

  it("passes right at the speed limit", () => {
    expect(judgeScan("890123", at(SCAN_MIN_LENGTH, SCAN_MAX_AVG_GAP_MS), true).ok).toBe(true);
  });

  it("refuses typing by hand", () => {
    expect(judgeScan("8901234567890", at(13, 180), true)).toEqual({ ok: false, reason: "TOO_SLOW" });
    expect(judgeScan("890123", at(6, SCAN_MAX_AVG_GAP_MS + 5), true)).toEqual({ ok: false, reason: "TOO_SLOW" });
  });

  it("refuses a code that is too short, even when fast", () => {
    expect(judgeScan("123", at(3, 5), true)).toEqual({ ok: false, reason: "TOO_SHORT" });
    expect(judgeScan("   12345  ", at(10, 5), true)).toEqual({ ok: false, reason: "TOO_SHORT" });
  });

  it("explains a scanner that sends no Enter", () => {
    expect(judgeScan("8901234567890", at(13, 8), false)).toEqual({ ok: false, reason: "NO_ENTER" });
  });

  it("does not guess from a single timestamp", () => {
    expect(judgeScan("8901234", [1000], true)).toEqual({ ok: false, reason: "TOO_SLOW" });
  });
});
