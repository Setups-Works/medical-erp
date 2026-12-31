"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CertificationEdit, CertinReport, ControlEdit, FindingCreate, FindingEdit, IncidentCreate, IncidentEdit, ReviewCreate, RuleEdit } from "@marunthagam/validation";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

const p = keys.platform;
const PATH = "/api/v1/platform/security";

/** A date and an optional time (local, India for staff) as an ISO instant; both empty means "now" (the API's default). */
function instant(date: string, time: string): string | undefined {
  if (!date && !time) return undefined;
  const day = date || new Date().toISOString().slice(0, 10);
  return new Date(`${day}T${time || "00:00"}:00`).toISOString();
}

export const useSecurityOptions = () => useQuery({ queryKey: p.securityOptions, queryFn: () => platformApi.get(`${PATH}/options`), staleTime: 5 * 60_000 });
export const useSecurityOverview = () => useQuery({ queryKey: p.securityOverview, queryFn: () => platformApi.get(`${PATH}/overview`) });

export type FindingFilter = { status: string; source: string; severity: string; q: string };
export const useFindings = (f: FindingFilter) =>
  useQuery({
    queryKey: p.findings({ ...f }),
    queryFn: () => platformApi.get(`${PATH}/findings`, { query: { status: f.status || undefined, source: f.source || undefined, severity: f.severity || undefined, q: f.q || undefined } }),
  });

export const useIncidents = (status: string) =>
  useQuery({ queryKey: p.incidents(status), queryFn: () => platformApi.get(`${PATH}/incidents`, { query: { status: status || undefined } }) });

export const useCertifications = () => useQuery({ queryKey: p.certifications, queryFn: () => platformApi.get(`${PATH}/certifications`) });
export const useControls = () => useQuery({ queryKey: p.controls, queryFn: () => platformApi.get(`${PATH}/controls`) });
export const useSecurityReviews = () => useQuery({ queryKey: p.securityReviews, queryFn: () => platformApi.get(`${PATH}/release-reviews`) });
export const useSecurityReview = (id: string, enabled: boolean) =>
  useQuery({ queryKey: p.securityReview(id), queryFn: () => platformApi.get(`${PATH}/release-reviews/{id}`, { params: { id } }), enabled });
export const useDetectionRules = () => useQuery({ queryKey: p.detectionRules, queryFn: () => platformApi.get(`${PATH}/detection-rules`) });
export const useSecurityAlerts = (status: string) =>
  useQuery({ queryKey: p.securityAlerts(status), queryFn: () => platformApi.get(`${PATH}/alerts`, { query: { status: status || undefined } }) });

/** Every write changes the numbers at the top and the change log, so the whole page's cache is refreshed. */
function useRefresh() {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: p.security }), qc.invalidateQueries({ queryKey: p.changes })]);
}

export function useCreateFinding() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: FindingCreate) => platformApi.post(`${PATH}/findings`, { body }), onSuccess: refresh });
}

/** Sends the version the finding was read at as If-Match; a 409 refreshes the list so the row shows what changed. */
export function useUpdateFinding() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: FindingEdit }) => platformApi.put(`${PATH}/findings/{id}`, { params: { id }, body, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useCreateIncident() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ detectedOn, detectedTime, ...v }: IncidentCreate) => platformApi.post(`${PATH}/incidents`, { body: { ...v, detectedAt: instant(detectedOn, detectedTime) } }),
    onSuccess: refresh,
  });
}

export function useUpdateIncident() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: IncidentEdit }) => platformApi.put(`${PATH}/incidents/{id}`, { params: { id }, body, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useReportIncident() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: CertinReport }) =>
      platformApi.post(`${PATH}/incidents/{id}/certin-report`, { params: { id }, body: { reference: body.reference, reportedAt: instant(body.reportedOn, body.reportedTime) }, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useUpdateCertification() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ code, version, body }: { code: string; version: number; body: CertificationEdit }) =>
      platformApi.put(`${PATH}/certifications/{code}`, { params: { code }, body: { status: body.status, note: body.note, targetOn: body.targetOn || undefined, lastOn: body.lastOn || undefined }, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useUpdateControl() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ code, version, body }: { code: string; version: number; body: ControlEdit }) => platformApi.put(`${PATH}/controls/{code}`, { params: { code }, body, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useUpdateSetting() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ code, version, value }: { code: string; version: number; value: number }) => platformApi.put(`${PATH}/settings/{code}`, { params: { code }, body: { value }, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useCreateReview() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: ReviewCreate) => platformApi.post(`${PATH}/release-reviews`, { body }), onSuccess: refresh });
}

export function useSetCheck() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, chapter, result, note }: { id: string; chapter: string; result: string; note: string }) =>
      platformApi.put(`${PATH}/release-reviews/{id}/checks/{chapter}`, { params: { id, chapter }, body: { result, note } }),
    onSettled: refresh,
  });
}

export function useUpdateRule() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ code, version, body }: { code: string; version: number; body: RuleEdit }) => platformApi.put(`${PATH}/detection-rules/{code}`, { params: { code }, body, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useHandleAlert() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, status }: { id: string; status: "ACKNOWLEDGED" | "RESOLVED" }) => platformApi.post(`${PATH}/alerts/{id}/handle`, { params: { id }, body: { status } }),
    onSettled: refresh,
  });
}
