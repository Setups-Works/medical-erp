import { describe, expect, it } from "vitest";
import { cashEntryForm } from "./cashEntry";

const ok = { date: "2026-12-19", accountId: "a", moneyId: "c", amount: "1500.50", narration: "" };

describe("cashEntryForm", () => {
  it("takes a full entry", () => {
    expect(cashEntryForm.safeParse(ok).success).toBe(true);
  });

  it.each(["0", "0.00", "-1", "1.005", ""])("refuses the amount %j", (amount) => {
    expect(cashEntryForm.safeParse({ ...ok, amount }).success).toBe(false);
  });

  it("needs both ledgers", () => {
    expect(cashEntryForm.safeParse({ ...ok, accountId: "" }).success).toBe(false);
    expect(cashEntryForm.safeParse({ ...ok, moneyId: "" }).success).toBe(false);
  });
});
