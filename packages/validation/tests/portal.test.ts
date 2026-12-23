import { describe, expect, it } from "vitest";
import { portalOrderForm, portalPasswordForm, portalSignInForm } from "../src/portal";

describe("portal password", () => {
  const first = (password: string, confirmPassword = password) => portalPasswordForm(10, "K7QM-2XRA-9TBD").safeParse({ password, confirmPassword }).error?.issues[0]?.message;
  it("accepts a long enough one", () => expect(first("sample shop 24")).toBeUndefined());
  it("refuses short, too many bytes, the shop code and a mismatch", () => {
    expect(first("short")).toBe("Use at least 10 characters.");
    expect(first("அ".repeat(25))).toBe("Use 10 to 72 characters.");
    expect(first("k7qm2xra9tbd")).toBe("Choose a password that isn't your shop code.");
    expect(first("sample shop 24", "sample shop 25")).toBe("The passwords don't match.");
  });
});

it("takes the shop code as people type it", () => {
  expect(portalSignInForm.safeParse({ shopCode: " k7qm 2xra-9tbd ", password: "x" }).success).toBe(true);
  expect(portalSignInForm.safeParse({ shopCode: "k7qm", password: "x" }).success).toBe(false);
});

it("an order needs a medicine and a quantity", () => {
  const ok = (lines: object[]) => portalOrderForm.safeParse({ expectedDate: "", notes: "", lines }).success;
  expect(ok([{ itemId: "i", qty: "10" }])).toBe(true);
  expect(ok([])).toBe(false);
  expect(ok([{ itemId: "i", qty: "0" }])).toBe(false);
});
