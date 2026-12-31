"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { OnboardingNudgeRequest, PlatformHelpCallScheduleRequest } from "@marunthagam/api-client";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

/** The onboarding pipeline (PLT-28, /platform/onboarding). */
export const PIPELINE_PAGE_SIZE = 25;
const BASE = "/api/v1/platform/onboarding";

export type PipelineFilter = { q?: string; stage?: string; helperId?: string; unassigned?: boolean; stuck?: boolean };

/** `days` undefined = the server's default period. */
export const useOnboardingOverview = (days: number | undefined, enabled: boolean) =>
  useQuery({
    queryKey: keys.platform.onboardingOverview(days),
    queryFn: () => platformApi.get(`${BASE}/overview`, { query: { days } }),
    enabled,
    placeholderData: keepPreviousData,
  });

export const useOnboardingBusinesses = (filter: PipelineFilter, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.platform.onboardingBusinesses(filter, page),
    queryFn: () => platformApi.get(`${BASE}/businesses`, { query: { ...filter, page, size: PIPELINE_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });

export const useOnboardingNudges = (id: string) =>
  useQuery({
    queryKey: keys.platform.onboardingNudges(id),
    queryFn: () => platformApi.get(`${BASE}/businesses/{id}/nudges`, { params: { id } }),
  });

/** `helperId` null removes the helper. */
export function useAssignHelper(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ helperId, version }: { helperId: string | null; version: number }) =>
      platformApi.put(`${BASE}/businesses/{id}/helper`, { params: { id }, body: { helperId: helperId ?? undefined }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.onboardingAll }),
  });
}

export function useSendNudge(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: OnboardingNudgeRequest) => platformApi.post(`${BASE}/businesses/{id}/nudges`, { params: { id }, body }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.onboardingAll }),
  });
}

/** Set-up calls owners asked for: the open ones, or the finished ones. */
export const useHelpCalls = (done: boolean, page: number) =>
  useQuery({
    queryKey: keys.platform.onboardingCalls(done, page),
    queryFn: () => platformApi.get(`${BASE}/calls`, { query: { done, page, size: PIPELINE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });

export function useScheduleHelpCall() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: PlatformHelpCallScheduleRequest }) =>
      platformApi.put(`${BASE}/calls/{id}/schedule`, { params: { id }, body, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.onboardingAll }),
  });
}

export function useCloseHelpCall() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, outcome }: { id: string; version: number; outcome: string }) =>
      platformApi.post(`${BASE}/calls/{id}/close`, { params: { id }, body: { outcome }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.onboardingAll }),
  });
}
