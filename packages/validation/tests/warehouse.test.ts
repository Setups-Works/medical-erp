import { describe, expect, it } from "vitest";
import { warehouseForm } from "../src";

const ok = { branchId: "b1", code: "MAIN-1", name: "Main godown", coldRoom: false, active: true };
const firstMessage = (v: unknown) => {
  const r = warehouseForm.safeParse(v);
  return r.success ? null : (r.error.issues[0]?.message ?? null);
};

describe("warehouseForm (same limits as the warehouse table in marunthagam-api)", () => {
  it("accepts a filled form and trims", () => {
    const r = warehouseForm.parse({ ...ok, code: " main/1 ", name: "  Main godown " });
    expect(r.code).toBe("main/1");
    expect(r.name).toBe("Main godown");
  });
  it("needs a branch, a code and a name", () => {
    expect(firstMessage({ ...ok, branchId: "" })).toBe("Choose a branch.");
    expect(firstMessage({ ...ok, code: "  " })).toBe("Enter a code.");
    expect(firstMessage({ ...ok, name: "  " })).toBe("Enter a name.");
  });
  it("limits the code to 30 letters, digits, hyphen, underscore or slash", () => {
    expect(warehouseForm.safeParse({ ...ok, code: "X".repeat(30) }).success).toBe(true);
    expect(firstMessage({ ...ok, code: "X".repeat(31) })).toBe("Use up to 30 characters.");
    for (const code of ["A B", "A.B", "A#"]) expect(firstMessage({ ...ok, code }), code).toBe("Use letters, digits, hyphen, underscore or slash.");
  });
  it("limits the name to 100 characters with no control characters", () => {
    expect(warehouseForm.safeParse({ ...ok, name: "n".repeat(100) }).success).toBe(true);
    expect(firstMessage({ ...ok, name: "n".repeat(101) })).toBe("Use up to 100 characters.");
    expect(firstMessage({ ...ok, name: "a\u0007b" })).toBe("Remove special characters.");
  });
});
