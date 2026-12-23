"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { deviceBridge, type DeviceRecord } from "@/lib/desktopDevice";
import { keys } from "@/lib/query/keys";

/** Where the signed-in person is signed in (PLT-11). */
export const useSignInSessions = () => useQuery({ queryKey: keys.signInSessions, queryFn: () => api.get("/api/v1/auth/sessions") });

export function useEndSession() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.delete("/api/v1/auth/sessions/{id}", { params: { id } }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.signInSessions }),
  });
}

/** Signs every session but this one out. Stops at the first failure; the list then shows what is left. */
export function useEndOtherSessions() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (ids: string[]) => {
      for (const id of ids) await api.delete("/api/v1/auth/sessions/{id}", { params: { id } });
    },
    onSettled: () => qc.invalidateQueries({ queryKey: keys.signInSessions }),
  });
}

/** The registration this desktop app remembers; null in a browser or when not linked. */
export const useThisDevice = () => useQuery({ queryKey: keys.thisDevice, queryFn: async () => (await deviceBridge()?.device.get()) ?? null, networkMode: "always" });

export function useLinkThisDevice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (record: DeviceRecord) => {
      const bridge = deviceBridge();
      if (!bridge || !(await bridge.device.set(record))) return false;
      // SEC-02: the server keeps the public half of this computer's signing key.
      const publicKey = await bridge.device.publicKey?.();
      if (publicKey) await api.put("/api/v1/sync/devices/{id}/key", { params: { id: record.id }, body: { publicKey } });
      return true;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.thisDevice }),
  });
}

/** Asks the server every minute whether this computer is still allowed. */
export const useThisDeviceStatus = (id: string | undefined) =>
  useQuery({
    queryKey: keys.thisDeviceStatus(id ?? ""),
    queryFn: async () => {
      const status = await api.get("/api/v1/sync/devices/{id}/status", { params: { id: id ?? "" } });
      // LIC-04: each sync brings a fresh certificate for offline use.
      if (status.licenseCertificate) await deviceBridge()?.license?.save(status.licenseCertificate);
      return status;
    },
    enabled: Boolean(id),
    refetchInterval: 60_000,
  });
