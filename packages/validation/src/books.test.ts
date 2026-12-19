import { describe, expect, it } from "vitest";
import { accountNameForm } from "./books";

describe("accountNameForm", () => {
  it("trims and accepts a name", () => {
    expect(accountNameForm.parse({ name: "  Shop cash " }).name).toBe("Shop cash");
  });

  it.each(["", "   ", "x".repeat(121), "a\tb"])("refuses %j", (name) => {
    expect(accountNameForm.safeParse({ name }).success).toBe(false);
  });
});
