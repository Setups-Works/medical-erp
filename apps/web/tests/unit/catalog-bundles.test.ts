import { ApiError, type Bundle, type BundleComponent } from "@marunthagam/api-client";
import { describe, expect, it } from "vitest";
import { bundleErrorTarget, bundleToForm, bundleToUpdateRequest, componentIssue, componentSummary, emptyBundleForm, fieldPath, formToCreateRequest, formToUpdateRequest, unusableCount } from "@/features/catalog/bundles";

const part = (name: string, qty: string, extra: Partial<BundleComponent> = {}): BundleComponent => ({ itemId: `id-${name}`, itemName: name, itemCode: undefined, itemActive: true, itemDiscontinued: false, qty, ...extra });
const kit = (extra: Partial<Bundle> = {}): Bundle => ({ id: "b1", name: "Dressing kit", code: "KIT-1", barcode: undefined, active: true, components: [part("Bandage", "2"), part("Gauze", "0.5")], version: 3, ...extra });

describe("componentSummary", () => {
  it("lists the medicines with their quantities", () => {
    expect(componentSummary([part("Bandage", "2"), part("Gauze", "0.5")])).toBe("Bandage × 2, Gauze × 0.5");
  });
  it("shortens a long list", () => {
    const many = ["A", "B", "C", "D", "E"].map((n) => part(n, "1"));
    expect(componentSummary(many)).toBe("A × 1, B × 1, C × 1 and 2 more");
    expect(componentSummary(many, 5)).toBe("A × 1, B × 1, C × 1, D × 1, E × 1");
  });
});

describe("unusable components", () => {
  it("names why a medicine can't be used any more", () => {
    expect(componentIssue(part("A", "1"))).toBeNull();
    expect(componentIssue(part("A", "1", { itemActive: false }))).toBe("Inactive");
    expect(componentIssue(part("A", "1", { itemDiscontinued: true }))).toBe("Discontinued");
  });
  it("counts them", () => {
    expect(unusableCount([part("A", "1"), part("B", "1", { itemActive: false }), part("C", "1", { itemDiscontinued: true })])).toBe(2);
    expect(unusableCount([])).toBe(0);
  });
});

describe("form and request", () => {
  it("starts with the fewest rows the server asks for", () => {
    expect(emptyBundleForm(2).components).toHaveLength(2);
    expect(emptyBundleForm(0).components).toHaveLength(1);
    expect(emptyBundleForm(3).components.every((c) => c.itemId === "" && c.qty === "1")).toBe(true);
  });
  it("fills the form from a bundle and leaves blank code and barcode as empty text", () => {
    const f = bundleToForm(kit());
    expect(f).toMatchObject({ name: "Dressing kit", code: "KIT-1", barcode: "", active: true });
    expect(f.components[1]).toEqual({ itemId: "id-Gauze", itemName: "Gauze", qty: "0.5" });
  });
  it("leaves a blank code and barcode out of the create body and drops the display name", () => {
    const body = formToCreateRequest({ name: "Kit", code: "  ", barcode: "", active: true, components: [{ itemId: "a", itemName: "A", qty: "1" }, { itemId: "b", itemName: "B", qty: "2" }] });
    expect(body).toEqual({ name: "Kit", code: undefined, barcode: undefined, components: [{ itemId: "a", qty: "1" }, { itemId: "b", qty: "2" }] });
  });
  it("sends the bundle's own active flag on an edit, and flips only active on a deactivate", () => {
    const v = { name: "Kit", code: "K", barcode: "", active: true, components: [{ itemId: "a", itemName: "A", qty: "1" }] };
    expect(formToUpdateRequest(v, false)).toMatchObject({ active: false, code: "K" });
    expect(bundleToUpdateRequest(kit(), false)).toEqual({ name: "Dressing kit", code: "KIT-1", barcode: undefined, active: false, components: [{ itemId: "id-Bandage", qty: "2" }, { itemId: "id-Gauze", qty: "0.5" }] });
  });
});

describe("API problems", () => {
  const problem = (code: string, extra: Record<string, unknown> = {}) => new ApiError(422, { code, detail: "Words from the server.", ...extra });
  it("turns an API field into a form path", () => {
    expect(fieldPath("components[1].qty")).toBe("components.1.qty");
    expect(fieldPath("name")).toBe("name");
  });
  it("puts a bundle problem under the field the server names", () => {
    expect(bundleErrorTarget(problem("CATALOG_BUNDLE_COMPONENT_INVALID", { field: "components[2].itemId" }))).toEqual({ path: "components.2.itemId", message: "Words from the server." });
    expect(bundleErrorTarget(problem("CATALOG_BUNDLE_NAME_TAKEN", { field: "name" }))?.path).toBe("name");
  });
  it("leaves other problems for the form's own message", () => {
    expect(bundleErrorTarget(problem("COMMON_VERSION_CONFLICT", { field: "name" }))).toBeNull();
    expect(bundleErrorTarget(problem("CATALOG_BUNDLE_NOT_FOUND"))).toBeNull();
    expect(bundleErrorTarget(new Error("x"))).toBeNull();
  });
});
