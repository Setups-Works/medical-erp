"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { keys } from "@/lib/query/keys";
import { portalApi } from "@/lib/portalApi";

// ---------------------------------------------------------------- the business's order page, the customer's side (OMN-02)
// Public endpoints: no Marunthagam sign-in is attached (same client as the retailer portal).

export const useShop = (key: string) => useQuery({ queryKey: keys.shop.info(key), queryFn: () => portalApi.get("/api/v1/public/shop/{key}", { params: { key } }), enabled: key !== "", retry: false });
export const useShopItems = (key: string, q: string) =>
  useQuery({ queryKey: keys.shop.items(key, q), queryFn: () => portalApi.get("/api/v1/public/shop/{key}/items", { params: { key }, query: { q } }), enabled: q.trim().length >= 2 });
export const useShopOrder = (key: string, ref: string) =>
  useQuery({ queryKey: keys.shop.order(key, ref), queryFn: () => portalApi.get("/api/v1/public/shop/{key}/orders/{ref}", { params: { key, ref } }), enabled: key !== "" && ref !== "", retry: false, refetchInterval: 60_000 });

type NewOrder = { ref: string; name: string; phone: string; address?: string; note?: string; lines: { itemId: string; qty: number }[] };

export function usePlaceOrder(key: string) {
  return useMutation({
    mutationFn: ({ order, prescription }: { order: NewOrder; prescription: File | null }) => {
      const formData = new FormData();
      formData.append("order", new Blob([JSON.stringify(order)], { type: "application/json" }));
      if (prescription) formData.append("prescription", prescription);
      return portalApi.post("/api/v1/public/shop/{key}/orders", { params: { key }, formData });
    },
  });
}

export function useCancelShopOrder(key: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (ref: string) => portalApi.post("/api/v1/public/shop/{key}/orders/{ref}/cancel", { params: { key, ref } }),
    onSettled: (_d, _e, ref) => { void qc.invalidateQueries({ queryKey: keys.shop.order(key, ref) }); },
  });
}
