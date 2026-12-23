"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Reliability (PLT-41, PLT-43, SEC-15)

const PATH = "/api/v1/platform/reliability";

export const useReliability = (enabled = true) => useQuery({ queryKey: keys.platform.reliability, queryFn: () => platformApi.get(PATH), enabled });

function useRefresh() {
  const qc = useQueryClient();
  return () => { void qc.invalidateQueries({ queryKey: keys.platform.reliability }); };
}

export function useUpdateReliabilitySetting() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ code, version, intValue, textValue }: { code: string; version: number; intValue?: number; textValue?: string }) => platformApi.put(`${PATH}/settings/{code}`, { params: { code }, body: { intValue, textValue }, ifMatch: version }), onSettled: refresh });
}
export function useRecordBackupCopy() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: { id: string; backupRunId: string; region: string; encrypted: boolean; keyRef?: string; immutableUntil?: string; deletionProtected: boolean; separateCredentials: boolean }) => platformApi.post(`${PATH}/copies`, { body }), onSettled: refresh });
}
export function useRecordRestoreDrill() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: { id: string; backupRunId?: string; startedAt: string; finishedAt: string; passed: boolean; note?: string }) => platformApi.post(`${PATH}/drills`, { body }), onSettled: refresh });
}
export function useRecordRecoveryWindow() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: { earliestRestorePoint: string; archiveLagMinutes: number }) => platformApi.put(`${PATH}/pitr`, { body }), onSettled: refresh });
}
export function useRecordMeasurement() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: { source: string; buildRef?: string; items: { id: string; code: string; valueMs: number }[] }) => platformApi.post(`${PATH}/measurements`, { body }), onSettled: refresh });
}
