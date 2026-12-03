import type { InventoryTile } from "@meno/api-client";

/** Tile order and titles. Tiles the server doesn't send are not drawn; keys we don't know are shown after these, titled from the key. */
export const TILE_TITLES: Record<string, string> = {
  STOCK_VALUE: "Stock value",
  LOW_STOCK: "Low stock",
  NEAR_EXPIRY: "Near expiry",
  EXPIRED: "Expired",
  DEAD_STOCK: "Dead stock",
  PENDING_GRNS: "Pending GRNs",
};

const ORDER = Object.keys(TILE_TITLES);

/** "STOCK_VALUE" -> "Stock value"; an unknown key "FOO_BAR" -> "Foo bar" so a new server tile still reads sensibly. */
export function tileTitle(key: string | undefined): string {
  if (!key) return "Figure";
  const known = TILE_TITLES[key];
  if (known) return known;
  const words = key.replaceAll("_", " ").toLowerCase().trim();
  return words ? words.charAt(0).toUpperCase() + words.slice(1) : "Figure";
}

/** Known tiles first in the fixed order, then any others as the server sent them. */
export function sortTiles(tiles: readonly InventoryTile[]): InventoryTile[] {
  const rank = (t: InventoryTile) => {
    const i = ORDER.indexOf(t.key ?? "");
    return i === -1 ? ORDER.length : i;
  };
  return [...tiles].sort((a, b) => rank(a) - rank(b));
}

export type TileView = { kind: "value"; value: string } | { kind: "unavailable"; reason?: string };

/**
 * What a tile shows. A value string is shown as the server sent it (never parsed or formatted: it may be money).
 * No value (null, undefined or blank) is "not available", whatever the status says, so nothing is ever shown as 0.
 */
export function tileView(tile: InventoryTile): TileView {
  const value = tile.value?.trim();
  if (value) return { kind: "value", value: tile.value as string };
  return { kind: "unavailable", reason: tile.reason?.trim() || undefined };
}
