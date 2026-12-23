import { describe, expect, it } from "vitest";
import { matchStatement, parseStatement } from "@/features/financeRegisters/statement";

describe("bank statement matching", () => {
  it("reads rows and matches by amount, direction and date, once each", () => {
    const { lines, bad } = parseStatement("Date,Amount,Description\n05/04/2026,1180.00,UPI\n2026-04-06,-500,Rent\n2026-04-06,-500,Rent again\nxx,1,no");
    expect(bad).toEqual([5]);
    const { matches, unmatched } = matchStatement(lines, [
      { id: "a", date: "2026-04-04", receipt: "1180.0000" },
      { id: "b", date: "2026-04-06", payment: "500.00" },
      { id: "c", date: "2026-04-09", payment: "500.00" },
    ]);
    expect(matches.map((m) => m.entryId)).toEqual(["a", "b"]);
    expect(unmatched).toHaveLength(1);
  });
});
