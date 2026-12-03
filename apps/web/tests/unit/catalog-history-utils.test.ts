import { describe, expect, it } from "vitest";
import { beforeAfterRows, dayHeading, fieldLabel, groupByDay, itemHistoryHref, timeText, type HistoryEntry } from "@/features/catalog/historyUtils";

const at = (day: string, hour: string) => new Date(`${day}T${hour}:00`).toISOString();

describe("groupByDay", () => {
  it("splits newest-first entries into one group per local day, keeping the order", () => {
    const entries: HistoryEntry[] = [
      { id: "3", at: at("2026-11-28", "15:00") },
      { id: "2", at: at("2026-11-28", "09:00") },
      { id: "1", at: at("2026-11-26", "11:00") },
    ];
    const groups = groupByDay(entries);
    expect(groups.map((g) => g.day)).toEqual(["2026-11-28", "2026-11-26"]);
    expect(groups[0]!.entries.map((e) => e.id)).toEqual(["3", "2"]);
  });

  it("returns no groups for no entries and one group for an entry without a time", () => {
    expect(groupByDay([])).toEqual([]);
    expect(groupByDay([{ id: "x" }]).map((g) => g.day)).toEqual([""]);
  });
});

describe("headings and times", () => {
  it("writes the day with its weekday and the time in 12-hour lower case", () => {
    expect(dayHeading("2026-11-28")).toBe("Saturday, 28 Nov 2026");
    expect(dayHeading("")).toBe("Date not recorded");
    expect(timeText(at("2026-11-28", "14:15"))).toBe("02:15 pm");
    expect(timeText(undefined)).toBe("");
  });
});

describe("fieldLabel", () => {
  it("uses the words for known fields and humanizes unknown ones", () => {
    expect(fieldLabel("packQuantity")).toBe("Units in a pack");
    expect(fieldLabel("shelfLifeDays")).toBe("Shelf life days");
    expect(fieldLabel("near_expiry")).toBe("Near expiry");
  });
});

describe("beforeAfterRows", () => {
  it("pairs each changed value with what it was, in words", () => {
    expect(beforeAfterRows({ schedule: null, active: true }, { schedule: "H", active: false })).toEqual([
      { key: "schedule", label: "Schedule", before: "empty", after: "H" },
      { key: "active", label: "Status", before: "Active", after: "Inactive" },
    ]);
  });

  it("shows an added record's values against empty and never prints JSON", () => {
    const rows = beforeAfterRows(null, { name: "ORS Powder", extra: { a: 1 }, tags: ["x", "y"] });
    expect(rows.map((r) => r.before)).toEqual(["empty", "empty", "empty"]);
    expect(rows.map((r) => r.after)).toEqual(["ORS Powder", "Updated", "x, y"]);
  });

  it("has no rows for an entry with no values", () => {
    expect(beforeAfterRows(null, null)).toEqual([]);
  });
});

describe("itemHistoryHref", () => {
  it("uses a query parameter for the static export", () => {
    expect(itemHistoryHref("a b")).toBe("/masters/items/history/?id=a%20b");
  });
});
