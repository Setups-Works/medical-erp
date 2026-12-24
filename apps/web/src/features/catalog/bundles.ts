/**
 * Pure helpers for Bundles / kits (CAT-26): form <-> request, the one-line component summary, which components are no
 * longer usable, and where an API problem belongs. Kept apart from utils.ts so the screen's logic is unit-tested without React.
 */
import { isApiError, type Bundle, type BundleComponent, type BundleUpdateRequest, type NewBundleRequest } from "@marunthagam/api-client";
import type { BundleForm, BundleValues } from "@marunthagam/validation";

export const BUNDLE_VIEW = "catalog.bundle.view";
export const BUNDLE_MANAGE = "catalog.bundle.manage";

/** Said on the page: how a bundle is sold. */
export const BUNDLE_NOT_BUILT = "Sell a bundle at the counter by its name, code or barcode: each component goes on the bill as its own line, so stock comes off the components.";
export const BUNDLE_EMPTY = "No bundles yet.";
export const BUNDLE_VERSION_CONFLICT = "Someone else changed this bundle. The list has been reloaded; open the bundle again to see the latest.";
/** Rules are the developer's until the business analyst confirms them. */
export const BUNDLE_RULES = [
  "A bundle is one sellable line made of 2 or more different medicines, with a quantity of each.",
  "Only active medicines that are not discontinued can be added. A bundle can't contain another bundle.",
  "Making a bundle inactive keeps it and its medicines for the record. No price is stored here yet.",
];

/** "Crepe bandage × 2, Gauze roll × 0.5 and 1 more": what a row shows under the name. */
export function componentSummary(components: readonly BundleComponent[], show = 3): string {
  const parts = components.slice(0, show).map((c) => `${c.itemName} × ${c.qty}`);
  const more = components.length - show;
  return more > 0 ? `${parts.join(", ")} and ${more} more` : parts.join(", ");
}

/** Why a component can't be used for a new bundle any more, or null when it is fine. */
export function componentIssue(c: Pick<BundleComponent, "itemActive" | "itemDiscontinued">): "Inactive" | "Discontinued" | null {
  if (c.itemActive === false) return "Inactive";
  if (c.itemDiscontinued) return "Discontinued";
  return null;
}

/** How many components of a bundle have gone inactive or discontinued since it was made. */
export const unusableCount = (components: readonly BundleComponent[]): number => components.filter((c) => componentIssue(c) !== null).length;

export const emptyComponent = { itemId: "", itemName: "", qty: "1" };

/** A new bundle starts with the fewest rows the server asks for. */
export function emptyBundleForm(minRows = 2): BundleForm {
  return { name: "", code: "", barcode: "", active: true, components: Array.from({ length: Math.max(1, minRows) }, () => ({ ...emptyComponent })) };
}

export function bundleToForm(b: Bundle): BundleForm {
  return {
    name: b.name ?? "",
    code: b.code ?? "",
    barcode: b.barcode ?? "",
    active: b.active ?? true,
    components: (b.components ?? []).map((c) => ({ itemId: c.itemId ?? "", itemName: c.itemName ?? "", qty: c.qty ?? "" })),
  };
}

const text = (v: string) => (v.trim() === "" ? undefined : v.trim());

/** The POST body: a blank code or barcode is left out, not sent as "". */
export function formToCreateRequest(v: BundleValues): NewBundleRequest {
  return { name: v.name, code: text(v.code), barcode: text(v.barcode), components: v.components.map((c) => ({ itemId: c.itemId, qty: c.qty })) };
}

/** The PUT body is the whole set of values; `active` comes from the bundle (the form has no such box). */
export function formToUpdateRequest(v: BundleValues, active: boolean): BundleUpdateRequest {
  return { ...formToCreateRequest(v), active };
}

/** The whole bundle as a PUT body with only `active` changed (deactivate / reactivate). */
export function bundleToUpdateRequest(b: Bundle, active: boolean): BundleUpdateRequest {
  return {
    name: b.name ?? "",
    code: b.code ?? undefined,
    barcode: b.barcode ?? undefined,
    active,
    components: (b.components ?? []).map((c) => ({ itemId: c.itemId ?? "", qty: c.qty ?? "" })),
  };
}

/** An API `field` such as `components[1].qty` as a react-hook-form path (`components.1.qty`). */
export function fieldPath(field: string): string {
  return field.replace(/\[(\d+)\]/g, ".$1");
}

/** Where a CATALOG_BUNDLE_* problem is shown: under its field when the server names one, else as a sentence on the form. */
export function bundleErrorTarget(error: unknown): { path: string; message: string } | null {
  if (!isApiError(error) || !error.code.startsWith("CATALOG_BUNDLE_")) return null;
  const field = error.problem.field;
  if (typeof field !== "string" || field === "") return null;
  return { path: fieldPath(field), message: error.detail ?? "Check this field." };
}

export const isVersionConflict = (error: unknown): boolean => isApiError(error) && error.code === "COMMON_VERSION_CONFLICT";
export const isForbidden = (error: unknown): boolean => isApiError(error) && error.status === 403;
