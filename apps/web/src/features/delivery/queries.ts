"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const useDeliveryBoard = (branchId: string) =>
  useQuery({ queryKey: keys.delivery(branchId), queryFn: () => api.get("/api/v1/sales/delivery", { query: { branchId: branchId || undefined } }) });

function useChange<V>(run: (v: V) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: run, onSettled: () => qc.invalidateQueries({ queryKey: ["sales", "delivery"] }) });
}

export const useAddRider = () => useChange((v: { branchId: string; name: string; phone: string }) => api.post("/api/v1/sales/delivery/riders", { body: v }));

export const useRiderActive = () =>
  useChange((v: { id: string; active: boolean }) => api.put("/api/v1/sales/delivery/riders/{id}", { params: { id: v.id }, body: { active: v.active } }));

export const useCreateOrder = () =>
  useChange((v: { branchId: string; billNo?: string; customerName: string; phone: string; address: string; amount?: string; cashOnDelivery: boolean }) =>
    api.post("/api/v1/sales/delivery/orders", { body: v }),
  );

export const useMoveOrder = () =>
  useChange((v: { id: string; status: string; riderId?: string }) => api.post("/api/v1/sales/delivery/orders/{id}/status", { params: { id: v.id }, body: { status: v.status, riderId: v.riderId } }));

export const useSettle = () =>
  useChange((v: { riderId: string; amount: string; key: string }) => api.post("/api/v1/sales/delivery/settlements", { body: { riderId: v.riderId, amount: v.amount }, idempotencyKey: v.key }));
