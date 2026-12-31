"use client";

import { useActiveBranch } from "./useActiveBranch";

/** The line above a document screen's title: the area and the branch being worked in ("Purchase · Anna Nagar"). */
export function useDocEyebrow(area: string): string {
  const { items, branch } = useActiveBranch();
  const name = branch?.name ?? (items.length === 1 ? items[0]?.name : items.length > 1 ? "All branches" : undefined);
  return name ? `${area} · ${name}` : area;
}
