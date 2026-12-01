import { describe, expect, it } from "vitest";
import { unitForm } from "../src/catalog";

const base = { code: "TAB", name: "Tablet", allowsDecimal: false, active: true };

describe("unitForm", () => {
  it("trims and upper-cases the code and trims the name", () => {
    const r = unitForm.parse({ ...base, code: " tab1 ", name: "  Tablet " });
    expect(r.code).toBe("TAB1");
    expect(r.name).toBe("Tablet");
  });

  it("accepts a 10-character code and refuses 11 or other characters", () => {
    expect(unitForm.safeParse({ ...base, code: "ABCDEFGHIJ" }).success).toBe(true);
    expect(unitForm.safeParse({ ...base, code: "ABCDEFGHIJK" }).success).toBe(false);
    const r = unitForm.safeParse({ ...base, code: "T-B" });
    expect(r.success).toBe(false);
    expect(r.error?.issues[0]?.message).toBe("Use 1 to 10 letters or digits.");
  });

  it("needs a code and a name, reporting both at once", () => {
    const r = unitForm.safeParse({ ...base, code: "  ", name: " " });
    expect(r.success).toBe(false);
    expect(r.error?.issues.map((i) => i.path[0])).toEqual(expect.arrayContaining(["code", "name"]));
    expect(r.error?.issues.find((i) => i.path[0] === "code")?.message).toBe("Enter a code.");
  });

  it("limits the name to 200 characters without control characters", () => {
    expect(unitForm.safeParse({ ...base, name: "x".repeat(200) }).success).toBe(true);
    expect(unitForm.safeParse({ ...base, name: "x".repeat(201) }).success).toBe(false);
    expect(unitForm.safeParse({ ...base, name: "Bad\u0007name" }).success).toBe(false);
  });

  it("needs the decimal and active flags as booleans", () => {
    expect(unitForm.safeParse({ ...base, allowsDecimal: "yes" }).success).toBe(false);
    expect(unitForm.parse({ ...base, allowsDecimal: true }).allowsDecimal).toBe(true);
  });
});
