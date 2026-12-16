import { describe, expect, it } from "vitest";
import { BATCH_CATEGORY_CODE_MESSAGE, batchCategoryForm, newBatchCategoryForm } from "../src/batchCategory";

const add = { code: "cold", name: "Cold chain", description: "" };

describe("newBatchCategoryForm", () => {
  it("trims and upper-cases the code and tidies the text", () => {
    const r = newBatchCategoryForm.parse({ code: "  cold_chain-1/a ", name: "  Cold   chain ", description: " Keep  at 2 to 8 " });
    expect(r).toEqual({ code: "COLD_CHAIN-1/A", name: "Cold chain", description: "Keep at 2 to 8" });
  });
  it("needs a code and refuses a bad one with the API's words", () => {
    const empty = newBatchCategoryForm.safeParse({ ...add, code: "  " });
    expect(empty.success).toBe(false);
    if (!empty.success) expect(empty.error.issues[0]?.message).toBe("Enter a category code.");
    for (const code of ["A B", "A.B", "X".repeat(31)]) {
      const r = newBatchCategoryForm.safeParse({ ...add, code });
      expect(r.success, code).toBe(false);
      if (!r.success) expect(r.error.issues[0]?.message).toBe(BATCH_CATEGORY_CODE_MESSAGE);
    }
    expect(newBatchCategoryForm.safeParse({ ...add, code: "X".repeat(30) }).success).toBe(true);
  });
  it("limits the name to 1-100 and the description to 0-300", () => {
    expect(newBatchCategoryForm.safeParse({ ...add, name: "  " }).success).toBe(false);
    expect(newBatchCategoryForm.safeParse({ ...add, name: "n".repeat(100) }).success).toBe(true);
    expect(newBatchCategoryForm.safeParse({ ...add, name: "n".repeat(101) }).success).toBe(false);
    expect(newBatchCategoryForm.safeParse({ ...add, description: "d".repeat(300) }).success).toBe(true);
    expect(newBatchCategoryForm.safeParse({ ...add, description: "d".repeat(301) }).success).toBe(false);
  });
  it("refuses control characters", () => {
    expect(newBatchCategoryForm.safeParse({ ...add, name: "Bad\u0007name" }).success).toBe(false);
    expect(newBatchCategoryForm.safeParse({ ...add, description: "Bad\u0001" }).success).toBe(false);
  });
});

describe("batchCategoryForm", () => {
  it("has no code and needs a name", () => {
    expect(batchCategoryForm.parse({ name: " High  value ", description: "" })).toEqual({ name: "High value", description: "" });
    const r = batchCategoryForm.safeParse({ name: "", description: "" });
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.message).toBe("Enter the category name.");
  });
});
