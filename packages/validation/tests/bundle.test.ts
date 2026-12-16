import { describe, expect, it } from "vitest";
import { BUNDLE_QTY_MESSAGE, bundleForm } from "../src/bundle";

const limits = { minComponents: 2, maxComponents: 3 };
const part = (itemId: string, qty = "1") => ({ itemId, itemName: itemId, qty });
const base = { name: "Dressing kit", code: "", barcode: "", active: true, components: [part("a"), part("b")] };

describe("bundleForm", () => {
  it("accepts a name with two medicines and trims and collapses the name", () => {
    const r = bundleForm(limits).parse({ ...base, name: "  Dressing   kit " });
    expect(r.name).toBe("Dressing kit");
    expect(r.code).toBe("");
  });

  it("needs a name and reports every field at once", () => {
    const r = bundleForm(limits).safeParse({ ...base, name: " ", code: "A B", barcode: "ab" });
    expect(r.success).toBe(false);
    const byField = Object.fromEntries((r.error?.issues ?? []).map((i) => [String(i.path[0]), i.message]));
    expect(byField.name).toBe("Enter the bundle name.");
    expect(byField.code).toBe("Use 1 to 30 letters, digits, dots, hyphens, underscores or slashes.");
    expect(byField.barcode).toBe("Use 3 to 48 letters, digits, dots, hyphens, underscores or slashes.");
  });

  it("limits the name to 200 characters", () => {
    expect(bundleForm(limits).safeParse({ ...base, name: "x".repeat(200) }).success).toBe(true);
    expect(bundleForm(limits).safeParse({ ...base, name: "x".repeat(201) }).success).toBe(false);
  });

  it("takes the component count limits from the server configuration", () => {
    const few = bundleForm(limits).safeParse({ ...base, components: [part("a")] });
    expect(few.error?.issues[0]?.message).toBe("Add at least 2 different medicines.");
    const many = bundleForm(limits).safeParse({ ...base, components: [part("a"), part("b"), part("c"), part("d")] });
    expect(many.error?.issues[0]?.message).toBe("A bundle can have at most 3 medicines.");
    expect(bundleForm({ minComponents: 1, maxComponents: 5 }).safeParse({ ...base, components: [part("a")] }).success).toBe(true);
  });

  it("refuses the same medicine twice, marking the second row", () => {
    const r = bundleForm(limits).safeParse({ ...base, components: [part("a"), part("b"), part("a", "2")] });
    expect(r.success).toBe(false);
    const issue = r.error?.issues.find((i) => i.message === "This medicine is already in the bundle.");
    expect(issue?.path).toEqual(["components", 2, "itemId"]);
  });

  it("needs a chosen medicine in every row", () => {
    const r = bundleForm(limits).safeParse({ ...base, components: [part("a"), part("")] });
    expect(r.error?.issues.find((i) => i.path.join(".") === "components.1.itemId")?.message).toBe("Choose a medicine.");
  });

  it("checks the quantity text: above 0, below 100000, up to 4 decimals", () => {
    const qtyOk = (qty: string) => bundleForm(limits).safeParse({ ...base, components: [part("a", qty), part("b")] }).success;
    for (const ok of ["1", "0.5", " 2 ", "99999.9999", "0.0001"]) expect(qtyOk(ok), ok).toBe(true);
    for (const bad of ["", "0", "0.0000", "-1", "1.00001", "100000", "1,5", "abc", "01"]) expect(qtyOk(bad), bad).toBe(false);
    const r = bundleForm(limits).safeParse({ ...base, components: [part("a", "0"), part("b")] });
    expect(r.error?.issues[0]?.message).toBe(BUNDLE_QTY_MESSAGE);
    expect(r.error?.issues[0]?.path).toEqual(["components", 0, "qty"]);
  });
});
