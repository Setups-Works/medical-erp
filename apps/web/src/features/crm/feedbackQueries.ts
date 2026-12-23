"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Customer feedback (ENG-02)

export const FEEDBACK_PAGE_SIZE = 20;

export const useFeedbackList = (status: string, maxRating: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.feedback.list(status, maxRating, page),
    queryFn: () => api.get("/api/v1/crm/feedback", { query: { status: status || undefined, maxRating: maxRating ? Number(maxRating) : undefined, page, size: FEEDBACK_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });

export const useFeedbackSettings = (enabled: boolean) => useQuery({ queryKey: keys.feedback.settings, queryFn: () => api.get("/api/v1/crm/feedback/settings"), enabled });

export function useSaveFeedbackSettings() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { enabled: boolean; template?: string; linkDays: number; question: string }) => api.put("/api/v1/crm/feedback/settings", { body }),
    onSuccess: (data) => qc.setQueryData(keys.feedback.settings, data),
  });
}

export function useFollowUpFeedback() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, status, staffNote }: { id: string; version: number; status: string; staffNote?: string }) => api.put("/api/v1/crm/feedback/{id}", { params: { id }, body: { status, staffNote }, ifMatch: version }),
    onSettled: () => { void qc.invalidateQueries({ queryKey: keys.feedback.all }); },
  });
}

export const usePublicFeedbackForm = (token: string) =>
  useQuery({ queryKey: keys.feedback.form(token), queryFn: () => api.get("/api/v1/public/feedback/{token}", { params: { token } }), enabled: token !== "", retry: false });

export function useSendFeedback(token: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { rating: number; comment?: string }) => api.post("/api/v1/public/feedback/{token}", { params: { token }, body }),
    onSuccess: (data) => qc.setQueryData(keys.feedback.form(token), data),
  });
}
