import { describe, expect, it } from "vitest";
import { formatCount, formatDateLong, formatFileSize, isoDateInZone } from "../src/format";
import { pageRangeText } from "../src/components/list";

describe("shared format helpers", () => {
  it("groups counts the Indian way", () => {
    expect(formatCount(154823)).toBe("1,54,823");
    expect(formatCount(999)).toBe("999");
    expect(formatCount(undefined)).toBe("0");
    expect(formatCount(-1200)).toBe("−1,200");
  });

  it("shows file sizes in B / KB / MB", () => {
    expect(formatFileSize(512)).toBe("512 B");
    expect(formatFileSize(2048)).toBe("2.0 KB");
    expect(formatFileSize(12_400_000)).toBe("11.8 MB");
  });

  it("says a date in words", () => {
    expect(formatDateLong("2026-04-01")).toBe("1 April 2026");
    expect(formatDateLong(undefined)).toBe("");
  });

  it("gives today in a time zone, whatever the browser's zone", () => {
    // 20:00 UTC on 31 Mar is already 1 Apr in India (UTC+5:30).
    expect(isoDateInZone("Asia/Kolkata", new Date("2026-03-31T20:00:00Z"))).toBe("2026-04-01");
    expect(isoDateInZone("UTC", new Date("2026-03-31T20:00:00Z"))).toBe("2026-03-31");
  });
});

describe("pagination text", () => {
  it("describes the page in view", () => {
    expect(pageRangeText(0, 50, 0, "medicines")).toBe("No medicines");
    expect(pageRangeText(0, 50, 12)).toBe("Showing 1–12 of 12");
    expect(pageRangeText(1, 50, 312)).toBe("Showing 51–100 of 312");
  });
});
