"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

const every = (seconds?: number) => (seconds ? seconds * 1000 : false);
const FINISHED = ["DELIVERED", "CANCELLED"];

/** Staff: a private link for the customer of an order, or for a rider. */
export const useMakeLink = () =>
  useMutation({ mutationFn: ({ kind, id }: { kind: "order" | "rider"; id: string }) => (kind === "order" ? api.post("/api/v1/sales/delivery/orders/{id}/tracking-link", { params: { id } }) : api.post("/api/v1/sales/delivery/riders/{id}/location-link", { params: { id } })) });

/** The customer's page asks again until the order is finished. */
export const useTracking = (token: string) =>
  useQuery({
    queryKey: keys.tracking.order(token),
    queryFn: () => api.get("/api/v1/public/delivery/tracking/{token}", { params: { token } }),
    enabled: token !== "",
    retry: false,
    refetchInterval: (q) => (FINISHED.includes(q.state.data?.status ?? "") ? false : every(q.state.data?.refreshSeconds)),
  });

export const useRiderSharing = (token: string) =>
  useQuery({ queryKey: keys.tracking.rider(token), queryFn: () => api.get("/api/v1/public/delivery/riders/{token}", { params: { token } }), enabled: token !== "", retry: false, refetchInterval: (q) => every(q.state.data?.refreshSeconds) });

export function useSharePosition(token: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { latitude: number; longitude: number }) => api.post("/api/v1/public/delivery/riders/{token}", { params: { token }, body }),
    onSuccess: (data) => qc.setQueryData(keys.tracking.rider(token), data),
  });
}

export function useStopSharing(token: string) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: () => api.delete("/api/v1/public/delivery/riders/{token}", { params: { token } }), onSettled: () => qc.invalidateQueries({ queryKey: keys.tracking.rider(token) }) });
}
