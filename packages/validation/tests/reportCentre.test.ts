import { describe, expect, it } from "vitest";
import { REPORT_FILTER_EMPTY_MESSAGE, REPORT_RANGE_MESSAGE, reportFilterForm, reportFilterNameMessage, reportFilterSearchMessage } from "../src/reportCentre";

const schema = reportFilterForm({ nameMax: 60, searchMax: 100 });
const base = { reportCode: "PURCHASE_HISTORY", name: " This quarter ", from: "2026-10-01", to: "2026-12-31", search: " cipla " };

describe("saved report filter", () => {
  it("trims and turns blanks into null", () => {
    expect(schema.parse(base)).toEqual({ reportCode: "PURCHASE_HISTORY", name: "This quarter", from: "2026-10-01", to: "2026-12-31", search: "cipla" });
    expect(schema.parse({ ...base, to: "", search: "" })).toMatchObject({ from: "2026-10-01", to: null, search: null });
  });

  it("checks the name, the search and the range with the API's words", () => {
    expect(schema.safeParse({ ...base, name: "A" }).error?.issues[0]?.message).toBe(reportFilterNameMessage(60));
    expect(schema.safeParse({ ...base, name: "n".repeat(61) }).error?.issues[0]?.message).toBe(reportFilterNameMessage(60));
    expect(schema.safeParse({ ...base, search: "c" }).error?.issues[0]?.message).toBe(reportFilterSearchMessage(100));
    expect(schema.safeParse({ ...base, search: "c".repeat(101) }).success).toBe(false);
    expect(schema.safeParse({ ...base, from: "2026-12-31", to: "2026-10-01" }).error?.issues[0]?.message).toBe(REPORT_RANGE_MESSAGE);
  });

  it("needs a report and at least one thing to filter by", () => {
    expect(schema.safeParse({ ...base, reportCode: "" }).error?.issues[0]?.message).toBe("Choose a report.");
    expect(schema.safeParse({ ...base, from: "", to: "", search: "" }).error?.issues[0]?.message).toBe(REPORT_FILTER_EMPTY_MESSAGE);
    expect(schema.safeParse({ ...base, from: "2026-10-01", to: "", search: "" }).success).toBe(true);
  });
});
