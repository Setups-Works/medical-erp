import type { Tint } from "@meno/ui";

/** The value the filter selects use for "no filter" (Radix Select can't hold an empty value). */
export const ANY = "ANY";

/** The API's code for "schedule not set yet" in the schedule filter (ItemController). */
export const NO_SCHEDULE = "NONE";

/** Search starts at 2 letters, like the API (CATALOG_SEARCH_TOO_SHORT). */
export const MIN_SEARCH = 2;

/** What to send as `q`: trimmed, single spaces, nothing until it is long enough. */
export function searchTerm(raw: string): string | undefined {
  const t = raw.trim().replace(/\s+/g, " ");
  return t.length >= MIN_SEARCH ? t : undefined;
}

/** "Strip of 15" from pack type + quantity; the DrugDB packaging label when that is all there is. */
export function packText(item: { packType?: string; packQuantity?: string; packLabel?: string }): string {
  if (item.packType && item.packQuantity) return `${item.packType} of ${item.packQuantity}`;
  if (item.packType) return item.packType;
  return item.packLabel ?? "";
}

/**
 * Schedule in words with a tint. Not set yet is shown on purpose: a pharmacist must confirm it before the
 * medicine is sold (catalog rule 2). Never colour alone (DESIGN_LANGUAGE §4).
 */
export function scheduleBadge(item: { schedule?: string; scheduleLabel?: string }): { label: string; tint: Tint } {
  if (!item.schedule) return { label: "Schedule not set", tint: "amber" };
  return { label: item.scheduleLabel ?? item.schedule, tint: item.schedule === "OTC" ? "slate" : "violet" };
}

/** "Showing 51–100 of 312" for the page envelope. */
export function rangeLabel(page: number, size: number, total: number): string {
  if (total === 0) return "No medicines";
  const first = page * size + 1;
  const last = Math.min(total, (page + 1) * size);
  return `Showing ${first}–${last} of ${total}`;
}
