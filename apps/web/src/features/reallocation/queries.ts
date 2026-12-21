"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Where non-moving or short-expiry stock could go; read-only, worked out from stock and sales each time. */
export const useReallocation = (fromBranchId: string, reason: string, enabled: boolean) =>
  useQuery({ queryKey: keys.reallocation.list(fromBranchId, reason), queryFn: () => api.get("/api/v1/stock-reallocation/suggestions", { query: { fromBranchId: fromBranchId || undefined, reason: reason || undefined } }), enabled });
