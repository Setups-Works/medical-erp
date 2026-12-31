"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CounterRequest, CounterUpdateRequest, DeviceRequest, PrinterProfileRequest, PrinterProfileUpdateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

const d = keys.devices;

/** The tenant's branches: where a device can be registered. They change on the branches step. */
export const useDeviceOptions = () => useQuery({ queryKey: d.options, queryFn: () => api.get("/api/v1/sync/devices/options") });

/** A pharmacy has a handful of counters, so one page of 200 covers it. */
export const useDevices = () => useQuery({ queryKey: d.list, queryFn: () => api.get("/api/v1/sync/devices", { query: { page: 0, size: 200 } }) });

/** Registering also marks the onboarding Devices step done, so the checklist is refreshed with the list. */
export function useRegisterDevice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: DeviceRequest) => api.post("/api/v1/sync/devices", { body }),
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: d.list }), qc.invalidateQueries({ queryKey: keys.onboarding.checklist })]),
  });
}

/** Rename or retire / reactivate; sends the version the row was read at as If-Match. */
export function useChangeDevice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, name, active, version }: { id: string; name: string; active: boolean; version: number }) =>
      api.put("/api/v1/sync/devices/{id}", { params: { id }, body: { name, active }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: d.list }),
  });
}

/** All of the tenant's printer profiles (active and inactive); a pharmacy has a handful, so one page of 200 covers it. */
export const usePrinterProfiles = () =>
  useQuery({ queryKey: d.printerProfiles, queryFn: () => api.get("/api/v1/sync/printer-profiles", { query: { page: 0, size: 200 } }) });

export function useCreatePrinterProfile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: PrinterProfileRequest) => api.post("/api/v1/sync/printer-profiles", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: d.printerProfiles }),
  });
}

/** A profile's name shows on counters, so the counter list is refreshed with it. */
export function useChangePrinterProfile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: PrinterProfileUpdateRequest; version: number }) =>
      api.put("/api/v1/sync/printer-profiles/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: d.printerProfiles }), qc.invalidateQueries({ queryKey: d.counters })]),
  });
}

export const useCounters = () => useQuery({ queryKey: d.counters, queryFn: () => api.get("/api/v1/sync/counters", { query: { page: 0, size: 200 } }) });

export function useCreateCounter() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: CounterRequest) => api.post("/api/v1/sync/counters", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: d.counters }),
  });
}

/** A counter's name shows on devices, so the device list is refreshed with it. */
export function useChangeCounter() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: CounterUpdateRequest; version: number }) =>
      api.put("/api/v1/sync/counters/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: d.counters }), qc.invalidateQueries({ queryKey: d.list })]),
  });
}

/** `counterId` undefined takes the device off its counter. */
export function useAssignCounter() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, counterId, version }: { id: string; counterId?: string; version: number }) =>
      api.put("/api/v1/sync/devices/{id}/counter", { params: { id }, body: { counterId }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: d.list }),
  });
}
