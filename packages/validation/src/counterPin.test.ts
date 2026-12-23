import { describe, expect, it } from "vitest";
import { counterPinForm, removeCounterPinForm } from "./counterPin";

describe("counter PIN forms", () => {
  const form = counterPinForm(4, 6);
  const ok = { password: "a-password", pin: "4821", confirmPin: "4821" };

  it("takes a PIN of the configured length, typed twice", () => {
    expect(form.safeParse(ok).success).toBe(true);
    expect(form.safeParse({ ...ok, pin: "482193", confirmPin: "482193" }).success).toBe(true);
  });

  it.each(["123", "1234567", "12a4", ""])("refuses %j", (pin) => {
    expect(form.safeParse({ ...ok, pin, confirmPin: pin }).success).toBe(false);
  });

  it("needs the password and a matching repeat", () => {
    expect(form.safeParse({ ...ok, password: "" }).success).toBe(false);
    expect(form.safeParse({ ...ok, confirmPin: "4820" }).success).toBe(false);
    expect(removeCounterPinForm.safeParse({ password: "" }).success).toBe(false);
  });
});
