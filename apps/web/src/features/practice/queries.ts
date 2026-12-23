"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

const p = keys.practice;

/** Status, the latest session and the guided tour with its progress. */
export const usePractice = (enabled = true) => useQuery({ queryKey: p.state, queryFn: () => api.get("/api/v1/onboarding/practice"), enabled });

/** The tour while practising: asked again on every page and every few seconds, because a posted bill ticks its step. */
export const usePracticeProgress = (enabled: boolean, page: string) =>
  useQuery({ queryKey: [...p.state, page], queryFn: () => api.get("/api/v1/onboarding/practice"), enabled, refetchInterval: 10_000, placeholderData: keepPreviousData });

/** Every command answers with the whole state; ending also marks the onboarding step done, so the checklist is refreshed. */
function usePracticeCommand<TArg>(run: (arg: TArg) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: run,
    onSettled: () => Promise.all([qc.invalidateQueries({ queryKey: p.state }), qc.invalidateQueries({ queryKey: keys.onboarding.checklist })]),
  });
}

export const useStartPractice = () => usePracticeCommand<void>(() => api.post("/api/v1/onboarding/practice/start"));
export const useEndPractice = () => usePracticeCommand<void>(() => api.post("/api/v1/onboarding/practice/end"));
export const useCompletePracticeStep = () =>
  usePracticeCommand<string>((code) => api.post("/api/v1/onboarding/practice/steps/{code}/complete", { params: { code } }));
