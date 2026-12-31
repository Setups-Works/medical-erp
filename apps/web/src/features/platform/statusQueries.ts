"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { instantFromZone } from "@marunthagam/ui";
import type { StatusNoticeValues, StatusUpdateValues } from "@marunthagam/validation";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

const PATH = "/api/v1/platform/status/notices";
export const STATUS_ZONE = "Asia/Kolkata";

/** Incidents and maintenance as staff see them, published or not. */
export const useStatusNotices = () => useQuery({ queryKey: keys.platform.statusNotices, queryFn: () => platformApi.get(PATH) });

/** Also refreshes the change log and the public page and banner. */
function useRefresh() {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: keys.platform.statusNotices }), qc.invalidateQueries({ queryKey: keys.platform.changes }), qc.invalidateQueries({ queryKey: keys.serviceStatus })]);
}

const times = (v: StatusNoticeValues) => ({
  startsAt: instantFromZone(v.startDate, v.startTime, STATUS_ZONE),
  endsAt: v.kind === "MAINTENANCE" ? instantFromZone(v.endDate, v.endTime, STATUS_ZONE) : undefined,
});

export function useCreateStatusNotice() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: (v: StatusNoticeValues) => platformApi.post(PATH, { body: { kind: v.kind, title: v.title, impact: v.impact, published: v.published, message: v.message, ...times(v) } }),
    onSuccess: refresh,
  });
}

/** Sends the version it was read at as If-Match; a 409 refreshes the list. */
export function useUpdateStatusNotice() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, values }: { id: string; version: number; values: StatusNoticeValues }) =>
      platformApi.put(`${PATH}/{id}`, { params: { id }, body: { title: values.title, impact: values.impact, published: values.published, ...times(values) }, ifMatch: version }),
    onSettled: refresh,
  });
}

export function usePostStatusUpdate() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, values }: { id: string; version: number; values: StatusUpdateValues }) =>
      platformApi.post(`${PATH}/{id}/updates`, { params: { id }, body: values, ifMatch: version }),
    onSettled: refresh,
  });
}
