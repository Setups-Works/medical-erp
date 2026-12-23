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
  useChange((v: { branchId: string; billNo?: string; customerName: string; phone: string; address: string; amount?: string; cashOnDelivery: boolean; pincode?: string }) =>
    api.post("/api/v1/sales/delivery/orders", { body: v }),
  );

export const useMoveOrder = () =>
  useChange((v: { id: string; status: string; riderId?: string }) => api.post("/api/v1/sales/delivery/orders/{id}/status", { params: { id: v.id }, body: { status: v.status, riderId: v.riderId } }));

export const useSettle = () =>
  useChange((v: { riderId: string; amount: string; key: string }) => api.post("/api/v1/sales/delivery/settlements", { body: { riderId: v.riderId, amount: v.amount }, idempotencyKey: v.key }));

// ---- fleet (DLV-03)
export const useFleet = (branchId: string, enabled: boolean) =>
  useQuery({ queryKey: keys.fleet.one(branchId), queryFn: () => api.get("/api/v1/sales/fleet", { query: { branchId: branchId || undefined } }), enabled });
export const useRiderPerformance = (branchId: string, from: string, to: string) =>
  useQuery({ queryKey: keys.fleet.performance(branchId, from, to), queryFn: () => api.get("/api/v1/sales/fleet/performance", { query: { branchId, from, to } }), enabled: Boolean(from && to) });
export const useDeliveryQuote = (branchId: string, pincode: string, amount: string) =>
  useQuery({
    queryKey: keys.fleet.quote(branchId, pincode, amount),
    queryFn: () => api.get("/api/v1/sales/delivery/quote", { query: { branchId, pincode, amount: amount || undefined } }),
    enabled: /^[1-9][0-9]{5}$/.test(pincode) && /^([0-9]{1,13}(\.[0-9]{1,2})?)?$/.test(amount),
  });

export type RiderBody = { name: string; phone: string; vehicleId?: string; shiftId?: string; licenceUntil?: string; active: boolean };
export type VehicleBody = { name: string; kind: string; registrationNo?: string; insuranceUntil?: string; pollutionUntil?: string; active: boolean };
export type ShiftBody = { name: string; startsAt: string; endsAt: string; days: number[]; active: boolean };
export type ZoneBody = { name: string; pincodes: string[]; charge: string; freeFrom?: string; active: boolean };
/** Adds with a branch, changes with an id and the version that was read. */
export type Target = { branchId: string; id?: string; version?: number };

export const useSaveRider = () =>
  useChange(({ to, body }: { to: Target; body: RiderBody }) => (to.id ? api.put("/api/v1/sales/fleet/riders/{id}", { params: { id: to.id }, body, ifMatch: to.version ?? 0 }) : api.post("/api/v1/sales/fleet/riders", { query: { branchId: to.branchId }, body })));
export const useSaveVehicle = () =>
  useChange(({ to, body }: { to: Target; body: VehicleBody }) => (to.id ? api.put("/api/v1/sales/fleet/vehicles/{id}", { params: { id: to.id }, body, ifMatch: to.version ?? 0 }) : api.post("/api/v1/sales/fleet/vehicles", { query: { branchId: to.branchId }, body })));
export const useSaveShift = () =>
  useChange(({ to, body }: { to: Target; body: ShiftBody }) => (to.id ? api.put("/api/v1/sales/fleet/shifts/{id}", { params: { id: to.id }, body, ifMatch: to.version ?? 0 }) : api.post("/api/v1/sales/fleet/shifts", { query: { branchId: to.branchId }, body })));
export const useSaveZone = () =>
  useChange(({ to, body }: { to: Target; body: ZoneBody }) => (to.id ? api.put("/api/v1/sales/fleet/zones/{id}", { params: { id: to.id }, body, ifMatch: to.version ?? 0 }) : api.post("/api/v1/sales/fleet/zones", { query: { branchId: to.branchId }, body })));
