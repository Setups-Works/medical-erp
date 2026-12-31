"use client";

import { useQueries, useQueryClient } from "@tanstack/react-query";
import { d, fixed } from "@marunthagam/billing-engine";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** What an order line shows of the shelf: how much can be sold, and the MRP and trade rate (PTR) of the batch that goes out first. */
export type ShelfFacts = { stock: string; mrp?: string; ptr?: string };

const batchesOf = (itemId: string) => ({
  queryKey: keys.inventory.batches(itemId),
  queryFn: () => api.get("/api/v1/stock/items/{itemId}/batches", { params: { itemId }, query: { includeEmpty: true } }),
  staleTime: 30_000,
});
type Batches = Awaited<ReturnType<ReturnType<typeof batchesOf>["queryFn"]>>;

/** Expired, blocked and empty batches can't be sold, so they don't count. */
function facts(data: Batches | undefined, branchId: string | undefined): ShelfFacts | undefined {
  if (!data) return undefined;
  const good = (data.batches ?? [])
    .filter((b) => (!branchId || b.branchId === branchId) && b.expiryState !== "EXPIRED" && b.status === "ACTIVE" && d(b.qty ?? "0").gt(0))
    .sort((a, b) => (a.expiryDate ?? "").localeCompare(b.expiryDate ?? ""));
  return { stock: d(fixed(good.reduce((sum, b) => sum.plus(b.qty ?? "0"), d(0)), 3)).toString(), mrp: good[0]?.mrp, ptr: good[0]?.ptr };
}

/** The shelf facts of the medicines on an order. A person who may not see stock gets none; the order works without them. */
export function useOrderStock(itemIds: readonly string[], branchId: string | undefined) {
  const canSee = usePermissions().has("inventory.stock.view");
  const qc = useQueryClient();
  const ids = [...new Set(itemIds)];
  const found = useQueries({ queries: ids.map((id) => ({ ...batchesOf(id), enabled: canSee, retry: false })) });
  return {
    of: (itemId: string) => facts(found[ids.indexOf(itemId)]?.data, branchId),
    /** For a medicine just picked, before it is a line. */
    fetch: async (itemId: string) => (canSee ? facts(await qc.fetchQuery(batchesOf(itemId)).catch(() => undefined), branchId) : undefined),
  };
}
