"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { OnboardingNudgeRequest } from "@marunthagam/api-client";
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
