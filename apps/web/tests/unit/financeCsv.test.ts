import { describe, expect, it } from "vitest";
import { csvText } from "@/features/finalAccounts/csv";

describe("csvText", () => {
  it("keeps negative amounts and defuses formulas", () => {
    expect(csvText([["-12.50", "=SUM(A1)", "-cmd", 'a"b']])).toBe('"-12.50","\'=SUM(A1)","\'-cmd","a""b"');
  });
});
