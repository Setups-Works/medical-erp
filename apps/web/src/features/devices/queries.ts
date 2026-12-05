"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { DeviceRequest } from "@meno/api-client";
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
