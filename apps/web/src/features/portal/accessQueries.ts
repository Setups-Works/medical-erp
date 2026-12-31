"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { InviteRetailerValues } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- retailer portal, the distributor's side (WHS-10)

type Ref = { id: string; version: number };

export const usePortalAccesses = () => useQuery({ queryKey: keys.trade.portal, queryFn: () => api.get("/api/v1/portal-accesses") });

function useRefresh() {
  const qc = useQueryClient();
  return () => void qc.invalidateQueries({ queryKey: keys.trade.portal });
}

export function useGivePortalAccess() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: InviteRetailerValues) => api.post("/api/v1/portal-accesses", { body }), onSuccess: refresh });
}

export function useNewPortalLink() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version }: Ref) => api.post("/api/v1/portal-accesses/{id}/link", { params: { id }, ifMatch: version }), onSettled: refresh });
}

export function useSetPortalStockView() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version, showStockQty }: Ref & { showStockQty: boolean }) => api.put("/api/v1/portal-accesses/{id}/stock-view", { params: { id }, ifMatch: version, body: { showStockQty } }), onSettled: refresh });
}

export function useEndPortalAccess() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version }: Ref) => api.post("/api/v1/portal-accesses/{id}/end", { params: { id }, ifMatch: version }), onSettled: refresh });
}
