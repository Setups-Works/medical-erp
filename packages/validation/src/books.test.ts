import { describe, expect, it } from "vitest";
import { accountNameForm, ledgerOpeningForm } from "./books";

describe("accountNameForm", () => {
  it("trims and accepts a name", () => {
    expect(accountNameForm.parse({ name: "  Shop cash " }).name).toBe("Shop cash");
  });

  it.each(["", "   ", "x".repeat(121), "a\tb"])("refuses %j", (name) => {
    expect(accountNameForm.safeParse({ name }).success).toBe(false);
  });
});

describe("ledgerOpeningForm", () => {
  it("takes an amount with a side, and zero without one", () => {
    expect(ledgerOpeningForm.safeParse({ amount: "2500.50", side: "DR" }).success).toBe(true);
    expect(ledgerOpeningForm.safeParse({ amount: "0", side: "" }).success).toBe(true);
  });

  it.each([
    { amount: "10", side: "" },
    { amount: "10.555", side: "DR" },
    { amount: "-1", side: "CR" },
    { amount: "", side: "" },
  ])("refuses %j", (value) => {
    expect(ledgerOpeningForm.safeParse(value).success).toBe(false);
  });
});
